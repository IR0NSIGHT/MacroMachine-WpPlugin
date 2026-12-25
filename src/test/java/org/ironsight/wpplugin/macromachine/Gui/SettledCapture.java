package org.ironsight.wpplugin.macromachine.Gui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.File;
import java.lang.ref.Reference;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;
import org.pepsoft.util.swing.TiledImageViewer;

/**
 * Screenshot harnesses: captures a component as soon as its picture has settled
 * instead of after a fixed wait. Settled means WorldPainter's map view has no
 * tile queued or rendering, and the picture stayed the same for
 * {@link #STILL_MS} (longer than the overlays' animation pauses).
 */
public final class SettledCapture
{
    private static final int POLL_MS = 50, STILL_MS = 500, TIMEOUT_MS = 30_000;

    private SettledCapture() {
    }

    /** Waits until {@code component} has settled and writes it as a PNG. */
    public static void save(JComponent component, File file) throws Exception {
        long start = System.currentTimeMillis();
        ImageIO.write(settled(component), "png", file);
        System.out.println(file.getName() + ": settled in " + (System.currentTimeMillis() - start) + " ms");
    }

    public static BufferedImage settled(JComponent component) throws Exception {
        long deadline = System.currentTimeMillis() + TIMEOUT_MS;
        BufferedImage previous = null;
        long stillSince = 0;
        while (true) {
            BufferedImage image = capture(component);
            long now = System.currentTimeMillis();
            if (previous == null || !samePixels(previous, image) || !mapIdle(component))
                stillSince = now;
            else if (now - stillSince >= STILL_MS)
                return image;
            if (now > deadline)
                throw new IllegalStateException("did not settle within " + TIMEOUT_MS + " ms: " + component);
            previous = image;
            Thread.sleep(POLL_MS);
        }
    }

    private static BufferedImage capture(JComponent component) throws Exception {
        var image = new BufferedImage[1];
        SwingUtilities.invokeAndWait(() -> {
            hideCarets(component);
            // paint at the screen's scale, as the window does: text laid out for a scaled
            // screen runs wider at scale 1 and HTML labels then cut it off; the picture is
            // then reduced to the component's size
            AffineTransform screen = component.getGraphicsConfiguration() == null
                    ? new AffineTransform()
                    : component.getGraphicsConfiguration().getDefaultTransform();
            int width = component.getWidth(), height = component.getHeight();
            var device = new BufferedImage((int) Math.ceil(width * screen.getScaleX()),
                    (int) Math.ceil(height * screen.getScaleY()), BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = device.createGraphics();
            g.transform(screen);
            component.paint(g);
            g.dispose();
            image[0] = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            g = image[0].createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(device, 0, 0, width, height, null);
            g.dispose();
        });
        return image[0];
    }

    /**
     * A blinking caret (a focused search field) would never let the picture settle.
     */
    private static void hideCarets(Component component) {
        if (component instanceof JTextComponent text && text.getCaret() != null) {
            text.getCaret().setBlinkRate(0);
            text.getCaret().setVisible(false);
        }
        if (component instanceof Container container)
            for (Component child : container.getComponents())
                hideCarets(child);
    }

    private static boolean samePixels(BufferedImage a, BufferedImage b) {
        return a.getWidth() == b.getWidth() && a.getHeight() == b.getHeight()
                && Arrays.equals(((DataBufferInt) a.getRaster().getDataBuffer()).getData(),
                        ((DataBufferInt) b.getRaster().getDataBuffer()).getData());
    }

    /** No map view in {@code component} has tiles queued or rendering. */
    private static boolean mapIdle(Component component) throws ReflectiveOperationException {
        if (component instanceof TiledImageViewer viewer && !viewerIdle(viewer))
            return false;
        if (component instanceof Container container)
            for (Component child : container.getComponents())
                if (!mapIdle(child))
                    return false;
        return true;
    }

    /**
     * WorldPainter keeps no public "rendering done": its render queue and the
     * placeholder it caches for tiles being rendered are private.
     */
    private static boolean viewerIdle(TiledImageViewer viewer) throws ReflectiveOperationException {
        var queue = (BlockingQueue<?>) field("queue").get(viewer);
        if (queue != null && !queue.isEmpty())
            return false;
        Object rendering = field("RENDERING").get(null);
        Object lock = field("TILE_CACHE_LOCK").get(viewer);
        synchronized (lock) {
            for (String caches : new String[]{"tileCaches", "dirtyTileCaches"})
                for (Map<?, ?> cache : ((Map<?, Map<?, Reference<?>>>) field(caches).get(viewer)).values())
                    if (cache.containsValue(rendering))
                        return false;
        }
        return true;
    }

    private static Field field(String name) throws NoSuchFieldException {
        Field field = TiledImageViewer.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}

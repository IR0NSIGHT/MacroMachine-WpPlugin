package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import java.awt.Component;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.awt.image.IndexColorModel;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.swing.SwingUtilities;
import org.pepsoft.worldpainter.brushes.Brush;
import org.pepsoft.worldpainter.brushes.RotatedBrush;
import org.slf4j.LoggerFactory;

/**
 * A brush's strengths from above, whatever its radius. Custom brushes are image
 * files, up to a quarter of a second each to read, so the pictures are made in
 * the background, several at a time and once each.
 */
final class BrushPicture
{
    private static final int RADIUS = 127, SIZE = 2 * RADIUS + 1;
    /** By brush without its rotation; only used on the EDT. */
    private static final Map<Brush, BrushPicture> PICTURES = new IdentityHashMap<>();
    /** Who to repaint once a picture that is being made is there. */
    private static final Map<Brush, Set<Component>> PENDING = new IdentityHashMap<>();
    private static final ExecutorService MAKER = Executors
            .newFixedThreadPool(Math.clamp(Runtime.getRuntime().availableProcessors() / 2, 1, 4), task -> {
                var thread = new Thread(task, "Brush pictures");
                thread.setDaemon(true);
                return thread;
            });

    private final byte[] strengths;
    /** The strengths as opacity of white, for dark tiles, and of black. */
    private final Image white, black;

    private BrushPicture(byte[] strengths) {
        this.strengths = strengths;
        white = image(strengths, (byte) 255);
        black = image(strengths, (byte) 0);
    }

    /**
     * The picture of a brush, or null while it is being made; {@code waiting} is
     * repainted when it is there.
     */
    static BrushPicture of(Brush brush, Component waiting) {
        Brush upright = unrotated(brush);
        BrushPicture picture = PICTURES.get(upright);
        if (picture != null)
            return picture;
        Set<Component> pending = PENDING.get(upright);
        if (pending == null) {
            pending = new HashSet<>();
            PENDING.put(upright, pending);
            Brush copy = upright.clone(); // the tool keeps using the original
            MAKER.execute(() -> {
                var made = new BrushPicture(sample(copy));
                SwingUtilities.invokeLater(() -> {
                    PICTURES.put(upright, made);
                    PENDING.remove(upright).forEach(Component::repaint);
                });
            });
        }
        pending.add(waiting);
        return null;
    }

    static Brush unrotated(Brush brush) {
        return brush instanceof RotatedBrush rotated ? rotated.getBrush() : brush;
    }

    static int degrees(Brush brush) {
        return brush instanceof RotatedBrush rotated ? rotated.getDegrees() : 0;
    }

    /** Without the file ending custom brushes have. */
    static String name(Brush brush) {
        return brush.getName().replaceFirst("(?i)\\.(png|jpe?g|bmp|gif|tiff?)$", "");
    }

    private static byte[] sample(Brush brush) {
        var strengths = new byte[SIZE * SIZE];
        try {
            brush.setRadius(RADIUS);
            for (int y = 0; y < SIZE; y++)
                for (int x = 0; x < SIZE; x++)
                    strengths[y * SIZE + x] = (byte) Math.round(brush.getFullStrength(x - RADIUS, y - RADIUS) * 255);
        } catch (RuntimeException exception) { // WorldPainter's for an unreadable image file
            LoggerFactory.getLogger(BrushPicture.class).error("Cannot draw brush {}", brush.getName(), exception);
        }
        return strengths;
    }

    private static Image image(byte[] strengths, byte grey) {
        var colour = new byte[256];
        var alpha = new byte[256];
        for (int i = 0; i < 256; i++) {
            colour[i] = grey;
            alpha[i] = (byte) i;
        }
        var image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_BYTE_INDEXED,
                new IndexColorModel(8, 256, colour, colour, colour, alpha));
        System.arraycopy(strengths, 0, ((DataBufferByte) image.getRaster().getDataBuffer()).getData(), 0,
                strengths.length);
        return image;
    }

    Image image(boolean onLight) {
        return onLight ? black : white;
    }

    /**
     * Strength (0..1) on the line from left to right through the centre of the
     * brush turned by {@code degrees}.
     *
     * @param across
     *            -1 (left edge) to 1 (right edge)
     */
    double profile(double across, int degrees) {
        double angle = -Math.toRadians(degrees);
        int x = (int) Math.round(RADIUS + across * RADIUS * Math.cos(angle));
        int y = (int) Math.round(RADIUS + across * RADIUS * Math.sin(angle));
        return (strengths[y * SIZE + x] & 0xFF) / 255.0;
    }
}

package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import java.awt.Component;
import java.awt.Image;
import java.awt.Rectangle;
import java.awt.geom.Path2D;
import java.lang.ref.SoftReference;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntSupplier;
import javax.swing.SwingUtilities;
import org.pepsoft.worldpainter.brushes.Brush;
import org.pepsoft.worldpainter.brushes.RotatedBrush;
import org.slf4j.LoggerFactory;

/**
 * How a brush looks as a mountain and from the side, whatever its radius.
 * Custom brushes are image files, up to a quarter of a second each to read, so
 * the pictures are made in the background, several at a time and once each.
 */
final class BrushPicture
{
    private static final int RADIUS = 127; // blocks
    static final int SIZE = 2 * RADIUS + 1;
    /**
     * By brush without its rotation; only used on the EDT. Made again when memory
     * was needed for something else.
     */
    private static final Map<Brush, SoftReference<BrushPicture>> PICTURES = new IdentityHashMap<>();
    /** Who to repaint once a picture that is being made is there. */
    private static final Map<Brush, Set<Component>> PENDING = new IdentityHashMap<>();
    private static final ExecutorService MAKER = Executors
            .newFixedThreadPool(Math.clamp(Runtime.getRuntime().availableProcessors() / 2, 1, 4), task -> {
                var thread = new Thread(task, "Brush pictures");
                thread.setDaemon(true);
                return thread;
            });

    private record View(int width, int degrees, int peak) {
    }

    /** 0 to 65535 for full strength, row by row. */
    private final char[] strengths;
    /**
     * Up to here the brush's image has a pixel for every block; above, WorldPainter
     * enlarges it and the terrain gets blurry.
     */
    final int sharpRadius;
    /** The shorter side of the brush's image, in pixels; 0 without one. */
    final int imageSize;
    /**
     * The mountains used last: the tile, the preview and the turned brush on the
     * map. Only used on the EDT once the picture is there.
     */
    private final Map<View, Image> mountains = new LinkedHashMap<>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<View, Image> eldest) {
            return size() > 4;
        }
    };
    private final Set<View> drawing = new HashSet<>();

    /** How detailed the lines on the map are. */
    private record Detail(int peak, int interval, int step) {
    }

    /** The lines last used on the map. */
    private Detail detail;
    private BrushContours.Lines contours;

    private BrushPicture(char[] strengths, int imageSize, int peak) {
        this.strengths = strengths;
        this.imageSize = imageSize;
        sharpRadius = imageSize == 0 ? Integer.MAX_VALUE : (imageSize - 1) / 2;
        // most are only seen as tiles
        var tile = new View(BrushPicker.pictureRect(new Rectangle(BrushPicker.TILE_WIDTH, 0)).width, 0, peak);
        mountains.put(tile, draw(tile));
    }

    /**
     * The picture of a brush, or null while it is being made; {@code waiting} is
     * repainted when it is there. Its tile is drawn {@code peak} blocks high.
     */
    static BrushPicture of(Brush brush, int peak, Component waiting) {
        Brush upright = unrotated(brush);
        SoftReference<BrushPicture> kept = PICTURES.get(upright);
        BrushPicture picture = kept == null ? null : kept.get();
        if (picture != null)
            return picture;
        Set<Component> pending = PENDING.get(upright);
        if (pending == null) {
            pending = new HashSet<>();
            PENDING.put(upright, pending);
            Brush copy = PreciseBrush.copyOf(upright);
            MAKER.execute(() -> {
                var made = new BrushPicture(sample(copy), WorldPainterBrushes.imageSize(upright), peak);
                SwingUtilities.invokeLater(() -> {
                    PICTURES.put(upright, new SoftReference<>(made));
                    PENDING.remove(upright).forEach(Component::repaint);
                });
            });
        }
        pending.add(waiting);
        return null;
    }

    /**
     * Brush images changed: all pictures are made again when they are next shown.
     */
    static void forgetAll() {
        PICTURES.clear();
    }

    static void inBackground(Runnable task) {
        MAKER.execute(task);
    }

    static Brush unrotated(Brush brush) {
        return switch (brush) {
            case PreciseBrush precise -> precise.upright();
            case RotatedBrush rotated -> rotated.getBrush();
            case null, default -> brush;
        };
    }

    static int degrees(Brush brush) {
        return switch (brush) {
            case PreciseBrush precise -> precise.degrees();
            case RotatedBrush rotated -> rotated.getDegrees();
            case null, default -> 0;
        };
    }

    /** Without the file ending custom brushes have. */
    static String name(Brush brush) {
        return brush.getName().replaceFirst("(?i)\\.(png|jpe?g|bmp|gif|tiff?)$", "");
    }

    private static char[] sample(Brush brush) {
        var strengths = new char[SIZE * SIZE];
        try {
            brush.setRadius(RADIUS);
            for (int y = 0; y < SIZE; y++)
                for (int x = 0; x < SIZE; x++)
                    strengths[y * SIZE + x] = (char) Math
                            .round(Math.clamp(brush.getFullStrength(x - RADIUS, y - RADIUS), 0f, 1f) * 65535);
        } catch (RuntimeException exception) { // WorldPainter's for an unreadable image file
            LoggerFactory.getLogger(BrushPicture.class).error("Cannot draw brush {}", brush.getName(), exception);
        }
        return strengths;
    }

    /**
     * The brush turned by {@code degrees} as a mountain {@code peak} blocks high,
     * in an image {@code width} pixels wide and high. While that is being drawn,
     * the closest one there is; {@code waiting} is repainted when it is done.
     *
     * @param turned
     *            the degrees wanted by the time the drawing starts
     */
    Image mountain(int width, int degrees, int peak, IntSupplier turned, Component waiting) {
        var view = new View(width, degrees, peak);
        Image drawn = mountains.get(view);
        if (drawn != null)
            return drawn;
        if (drawing.add(view))
            MAKER.execute(() -> {
                if (peak != BrushPicker.peak() || degrees != turned.getAsInt()) { // a slider has moved on
                    SwingUtilities.invokeLater(() -> {
                        drawing.remove(view);
                        waiting.repaint(); // it may have come back meanwhile
                    });
                    return;
                }
                Image made = draw(view);
                SwingUtilities.invokeLater(() -> {
                    drawing.remove(view);
                    mountains.put(view, made);
                    waiting.repaint();
                });
            });
        Image closest = null;
        for (var other : mountains.entrySet()) // the last used one of this size, or any
            if (closest == null || other.getKey().width == width)
                closest = other.getValue();
        return closest;
    }

    /**
     * The brush's contour lines for the map: every 10 blocks for a mountain
     * {@code signedPeak} blocks high, or further apart where they would run
     * together.
     *
     * @param pixels
     *            how wide the brush is on the screen
     */
    synchronized BrushContours.Lines contours(int signedPeak, double pixels) {
        int peak = Math.abs(signedPeak); // a hole has the lines of its mountain
        int interval = BrushMountain.CONTOUR;
        while (interval < peak && pixels / 2 * interval / peak < 4)
            interval *= 2;
        int step = 1;
        while (step < 16 && step * pixels / SIZE < 2)
            step *= 2;
        var wanted = new Detail(peak, interval, step);
        if (!wanted.equals(detail)) {
            var heights = new Path2D.Double();
            for (int height = interval; height < peak; height += interval)
                heights.append(BrushContours.trace(strengths, SIZE, (double) height / peak, step), false);
            contours = new BrushContours.Lines(BrushContours.trace(strengths, SIZE, 0.02, step), heights);
            detail = wanted;
        }
        return contours;
    }

    private Image draw(View view) {
        return BrushMountain.render(strengths, SIZE, view.width, view.degrees, view.peak);
    }

    /**
     * Strength (0..1) on the line from left to right through the centre of the
     * brush turned by {@code degrees}.
     *
     * @param across
     *            -1 (left edge) to 1 (right edge); 0 is returned beside the brush
     */
    double profile(double across, int degrees) {
        double angle = -Math.toRadians(degrees);
        int x = (int) Math.round(RADIUS + across * RADIUS * Math.cos(angle));
        int y = (int) Math.round(RADIUS + across * RADIUS * Math.sin(angle));
        return x < 0 || y < 0 || x >= SIZE || y >= SIZE ? 0 : strengths[y * SIZE + x] / 65535.0;
    }
}

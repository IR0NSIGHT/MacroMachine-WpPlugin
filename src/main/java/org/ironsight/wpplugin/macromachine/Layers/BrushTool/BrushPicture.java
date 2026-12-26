package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import java.awt.Component;
import java.awt.Image;
import java.awt.Rectangle;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.swing.SwingUtilities;
import org.ironsight.wpplugin.macromachine.Gui.ItemPicker.GridPicker;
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

    private record View(int width, int degrees) {
    }

    /** 0 to 65535 for full strength, row by row. */
    private final char[] strengths;
    /**
     * The mountains drawn last: the tile, the preview and the turned brush on the
     * map.
     */
    private final Map<View, Image> mountains = new LinkedHashMap<>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<View, Image> eldest) {
            return size() > 4;
        }
    };

    private BrushPicture(char[] strengths) {
        this.strengths = strengths;
        mountain(BrushPicker.pictureRect(new Rectangle(GridPicker.TILE, 0)).width, 0); // most are only seen as tiles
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
     * The brush turned by {@code degrees} as a mountain, {@code width} pixels wide
     * and high.
     */
    Image mountain(int width, int degrees) {
        return mountains.computeIfAbsent(new View(width, degrees),
                view -> BrushMountain.render(strengths, SIZE, width, degrees));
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
        return strengths[y * SIZE + x] / 65535.0;
    }
}

package org.ironsight.wpplugin.macromachine.Layers.HeightBrush;

import java.awt.Rectangle;
import java.awt.geom.AffineTransform;
import java.awt.geom.NoninvertibleTransformException;
import java.awt.geom.Rectangle2D;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.PreciseBrush;
import org.pepsoft.worldpainter.brushes.Brush;

/**
 * The shape of a brush placed on the map: turned, scaled and mirrored, which
 * WorldPainter's brushes cannot be.
 */
final class PlacedMountain
{
    /**
     * The strengths of an upright brush at one size, its strongest point at full
     * strength: reading a brush at a new size takes long, so while a mountain is
     * scaled one serves until the mountain is larger or half as large.
     */
    static final class Samples
    {
        /** Finer than this no brush image is. */
        private static final int MAX_RADIUS = 1024;

        final Brush brush;
        final int radius;
        private final float[] strengths;

        private Samples(Brush upright, int radius) {
            this.brush = upright;
            this.radius = radius;
            Brush copy = PreciseBrush.copyOf(upright);
            copy.setRadius(radius);
            int size = 2 * radius + 1;
            strengths = new float[size * size];
            float best = 0;
            for (int y = 0, at = 0; y < size; y++)
                for (int x = 0; x < size; x++, at++) {
                    strengths[at] = copy.getFullStrength(x - radius, y - radius);
                    best = Math.max(best, strengths[at]);
                }
            if (best > 0 && best < 1)
                for (int at = 0; at < strengths.length; at++)
                    strengths[at] /= best;
        }

        /** {@code last} if it fits, or null for none yet. */
        static Samples of(Brush upright, AffineTransform toWorld, Samples last) {
            double longest = Math.max(Math.hypot(toWorld.getScaleX(), toWorld.getShearY()),
                    Math.hypot(toWorld.getScaleY(), toWorld.getShearX()));
            int radius = 32;
            while (radius < longest && radius < MAX_RADIUS)
                radius *= 2;
            return last != null && last.brush == upright && last.radius == radius ? last : new Samples(upright, radius);
        }

        /** At the brush's edge its last strength goes on. */
        private float at(int x, int y) {
            return strengths[(Math.clamp(y, -radius, radius) + radius) * (2 * radius + 1)
                    + Math.clamp(x, -radius, radius) + radius];
        }
    }

    private final Samples samples;
    private final AffineTransform toBrush;
    private final Rectangle bounds;

    /**
     * @param toWorld
     *            from the brush's square, -1 to 1 in both directions, to the map
     */
    PlacedMountain(Samples samples, AffineTransform toWorld) throws NoninvertibleTransformException {
        this.samples = samples;
        toBrush = toWorld.createInverse();
        bounds = toWorld.createTransformedShape(new Rectangle2D.Double(-1, -1, 2, 2)).getBounds();
    }

    /** All positions the mountain can reach. */
    Rectangle bounds() {
        return new Rectangle(bounds);
    }

    /** The share of the mountain's height (0..1) at a position. */
    double share(int x, int y) {
        // from the middle of the block, in blocks of the brush
        double worldX = x + 0.5, worldY = y + 0.5, half = samples.radius + 0.5;
        double column = half * (toBrush.getScaleX() * worldX + toBrush.getShearX() * worldY + toBrush.getTranslateX());
        double row = half * (toBrush.getShearY() * worldX + toBrush.getScaleY() * worldY + toBrush.getTranslateY());
        if (Math.abs(column) > half || Math.abs(row) > half)
            return 0;
        int left = (int) Math.floor(column), top = (int) Math.floor(row);
        double right = column - left, below = row - top;
        return (samples.at(left, top) * (1 - right) + samples.at(left + 1, top) * right) * (1 - below)
                + (samples.at(left, top + 1) * (1 - right) + samples.at(left + 1, top + 1) * right) * below;
    }
}

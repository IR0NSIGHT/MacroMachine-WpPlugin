package org.ironsight.wpplugin.macromachine.Layers.HeightBrush;

import java.awt.Rectangle;
import java.awt.geom.AffineTransform;
import java.awt.geom.NoninvertibleTransformException;
import java.awt.geom.Rectangle2D;
import org.pepsoft.worldpainter.brushes.Brush;

/**
 * The shape of a brush placed on the map: turned, scaled and mirrored, which
 * WorldPainter's brushes cannot be. It is read from the brush at the size it is
 * placed with, so it is as sharp as painting with it.
 */
final class PlacedMountain
{
    /**
     * Larger ones are enlarged from this radius: a brush keeps every strength in
     * memory.
     */
    private static final int MAX_RADIUS = 1500;

    private final Brush brush;
    private final int radius;
    private final AffineTransform toBrush;
    private final Rectangle bounds;
    /** Brings the brush's strongest point to full strength. */
    private final double factor;

    /**
     * @param upright
     *            the brush without its own rotation
     * @param toWorld
     *            from the brush's square, -1 to 1 in both directions, to the map
     */
    PlacedMountain(Brush upright, AffineTransform toWorld) throws NoninvertibleTransformException {
        toBrush = toWorld.createInverse();
        bounds = toWorld.createTransformedShape(new Rectangle2D.Double(-1, -1, 2, 2)).getBounds();
        double longest = Math.max(Math.hypot(toWorld.getScaleX(), toWorld.getShearY()),
                Math.hypot(toWorld.getScaleY(), toWorld.getShearX()));
        radius = Math.clamp(Math.round(longest), 1, MAX_RADIUS);
        brush = upright.clone(); // the tool keeps using the original
        brush.setRadius(radius);
        float best = 0;
        for (int y = -radius; y <= radius; y++)
            for (int x = -radius; x <= radius; x++)
                best = Math.max(best, brush.getFullStrength(x, y));
        factor = best > 0 ? 1.0 / best : 0;
    }

    /** All positions the mountain can reach. */
    Rectangle bounds() {
        return new Rectangle(bounds);
    }

    /** The share of the mountain's height (0..1) at a position. */
    double share(int x, int y) {
        // from the middle of the block, in blocks of the brush
        double worldX = x + 0.5, worldY = y + 0.5, half = radius + 0.5;
        double column = half * (toBrush.getScaleX() * worldX + toBrush.getShearX() * worldY + toBrush.getTranslateX());
        double row = half * (toBrush.getShearY() * worldX + toBrush.getScaleY() * worldY + toBrush.getTranslateY());
        if (Math.abs(column) > half || Math.abs(row) > half)
            return 0;
        int left = (int) Math.floor(column), top = (int) Math.floor(row);
        double right = column - left, below = row - top;
        return factor * ((strength(left, top) * (1 - right) + strength(left + 1, top) * right) * (1 - below)
                + (strength(left, top + 1) * (1 - right) + strength(left + 1, top + 1) * right) * below);
    }

    /** At the brush's edge its last strength goes on. */
    private float strength(int x, int y) {
        return brush.getFullStrength(Math.clamp(x, -radius, radius), Math.clamp(y, -radius, radius));
    }
}

package org.ironsight.wpplugin.macromachine.Layers.HeightBrush;

import static org.pepsoft.worldpainter.Constants.MEDIUM_BLOBS;

import org.pepsoft.util.PerlinNoise;
import org.pepsoft.worldpainter.brushes.Brush;

/**
 * The mountain a brush makes, as WorldPainter's Raise Mountain: the brush's
 * shape with a little noise, its peak where the brush is strongest.
 */
final class MountainShape
{
    /** The noise of Raise Mountain. */
    private static final PerlinNoise NOISE = new PerlinNoise(67);

    private final Brush brush;
    /** The brush's strongest point, from its centre. */
    final int peakX, peakY;
    /** Brings that point to full strength. */
    private final float factor;

    MountainShape(Brush brush) {
        this.brush = brush;
        int bestX = 0, bestY = 0;
        float best = brush.getFullStrength(0, 0);
        int radius = brush.getEffectiveRadius();
        // ring by ring: of equally strong points the one nearest the centre wins
        for (int r = 1; r <= radius && best < 1f; r++)
            for (int i = -r + 1; i <= r; i++)
                for (int[] at : new int[][]{{i, -r}, {r, i}, {-i, r}, {-r, -i}}) {
                    float strength = brush.getFullStrength(at[0], at[1]);
                    if (strength > best) {
                        best = strength;
                        bestX = at[0];
                        bestY = at[1];
                    }
                }
        peakX = bestX;
        peakY = bestY;
        factor = best > 0f ? 1f / best : 1f;
    }

    /**
     * The share of the peak's height (0..1) a mountain centred at
     * {@code (centreX, centreY)} has at a position; 1 at the peak.
     */
    float share(int centreX, int centreY, int x, int y) {
        float strength = Math.min(factor * brush.getFullStrength(x - centreX, y - centreY), 1f);
        if (strength <= 0f)
            return 0f;
        float noiseRange = (0.5f - Math.abs(strength - 0.5f)) / 5;
        float noise = NOISE.getPerlinNoise(x / MEDIUM_BLOBS, y / MEDIUM_BLOBS);
        return Math.clamp(strength + noise * noiseRange * strength, 0f, 1f);
    }
}

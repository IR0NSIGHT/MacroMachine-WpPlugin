package org.ironsight.wpplugin.macromachine.Layers.WaterBrush;

import java.util.HashMap;
import java.util.Map;
import org.pepsoft.worldpainter.Dimension;
import org.pepsoft.worldpainter.layers.FloodWithLava;

/**
 * One stroke of the Water Brush: the water surface it builds in every column it
 * touched. WorldPainter stores water levels in whole blocks only, so the stroke
 * keeps the fractions per column and writes the rounded surface; they are
 * dropped when the stroke ends.
 */
final class WaterStroke
{
    /** What the brush does to the fluid type of the columns it leaves wet. */
    enum Fluid {
        KEEP, WATER, LAVA
    }

    /** Which way Flatten may move a surface. */
    enum Direction {
        BOTH, UP, DOWN
    }

    private final Dimension dimension;
    private final Fluid fluid;
    private final int minHeight, maxLevel;
    /** Surface per column (x, y packed into a long), with its fractions. */
    private final Map<Long, Float> surfaces = new HashMap<>();

    WaterStroke(Dimension dimension, Fluid fluid) {
        this.dimension = dimension;
        this.fluid = fluid;
        this.minHeight = dimension.getMinHeight();
        this.maxLevel = dimension.getMaxHeight() - 1;
    }

    /**
     * The level Raise/Lower pulls the brush towards this tick, like WorldPainter's
     * Raise Pyramid: the surface under the cursor (its terrain, if dry) moved by
     * {@code blocks}. Every column then follows with {@link #flatten}, up only when
     * raising and down only when lowering, so the water stays level with the
     * cursor instead of following the terrain.
     */
    float raiseLowerLevel(int centreX, int centreY, float blocks, boolean lower) {
        float surface = surface(centreX, centreY);
        return lower ? surface - blocks : surface + blocks;
    }

    /**
     * Pulls the surface {@code strength} (0..1) of the way to {@code target}; a dry
     * column's surface is its terrain. {@link Direction#UP} only raises,
     * {@link Direction#DOWN} only lowers.
     */
    void flatten(int x, int y, float strength, float target, Direction direction) {
        float surface = surface(x, y);
        if ((direction == Direction.UP && target <= surface) || (direction == Direction.DOWN && target >= surface)) {
            if (isWet(dimension, x, y))
                applyFluid(x, y);
            return;
        }
        write(x, y, strength * target + (1 - strength) * surface);
    }

    /**
     * Water surface of a wet column, terrain height of a dry one: where Flatten's
     * target is picked.
     */
    static int surfaceOrTerrain(Dimension dimension, int x, int y) {
        return Math.max(dimension.getWaterLevelAt(x, y), dimension.getIntHeightAt(x, y));
    }

    static boolean isWet(Dimension dimension, int x, int y) {
        return dimension.getWaterLevelAt(x, y) > dimension.getIntHeightAt(x, y);
    }

    /** The surface this stroke built in a column, with its fractions, or its stored one. */
    float surface(int x, int y) {
        Float surface = surfaces.get(key(x, y));
        return surface != null ? surface : surfaceOrTerrain(dimension, x, y);
    }

    /**
     * Keeps {@code surface} for the next tick and stores it rounded. A column that
     * falls dry gets the lowest level and loses the lava flag, so nothing hidden
     * stays under the terrain.
     */
    private void write(int x, int y, float surface) {
        surface = Math.clamp(surface, minHeight, maxLevel);
        surfaces.put(key(x, y), surface);
        int level = Math.round(surface);
        int terrain = dimension.getIntHeightAt(x, y);
        if (level <= terrain) {
            if (isWet(dimension, x, y)) {
                dimension.setWaterLevelAt(x, y, minHeight);
                if (dimension.getBitLayerValueAt(FloodWithLava.INSTANCE, x, y))
                    dimension.setBitLayerValueAt(FloodWithLava.INSTANCE, x, y, false);
            }
            return;
        }
        if (dimension.getWaterLevelAt(x, y) != level)
            dimension.setWaterLevelAt(x, y, level);
        applyFluid(x, y);
    }

    private void applyFluid(int x, int y) {
        if (fluid == Fluid.KEEP)
            return;
        boolean lava = fluid == Fluid.LAVA;
        if (dimension.getBitLayerValueAt(FloodWithLava.INSTANCE, x, y) != lava)
            dimension.setBitLayerValueAt(FloodWithLava.INSTANCE, x, y, lava);
    }

    private static long key(int x, int y) {
        return ((long) x << 32) | (y & 0xFFFFFFFFL);
    }
}

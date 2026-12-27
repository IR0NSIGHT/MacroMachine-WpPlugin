package org.ironsight.wpplugin.macromachine.Layers.HeightBrush;

import static org.pepsoft.worldpainter.Constants.TILE_SIZE;
import static org.pepsoft.worldpainter.Constants.TILE_SIZE_BITS;
import static org.pepsoft.worldpainter.Constants.TILE_SIZE_MASK;

import java.util.HashMap;
import java.util.Map;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.Direction;
import org.pepsoft.worldpainter.Dimension;
import org.pepsoft.worldpainter.Tile;

/**
 * One stroke of the Height Brush. WorldPainter stores heights in steps of 1/256
 * block and cuts off the rest, so its own tools lose weak raising and
 * exaggerate weak lowering. The stroke instead keeps how far it moved every
 * position since it began, with all fractions, and writes that rounded the same
 * way up and down: raising and then lowering by the same strokes restores the
 * terrain.
 */
final class TerrainStroke
{
    /** WorldPainter's height steps per block. */
    private static final float STEPS = 256f;
    /** Smooth averages this many blocks to each side, as WorldPainter's Smooth. */
    private static final int SMOOTH_REACH = 5;

    /** A tile as it was when the stroke began, and the stroke's change to it. */
    private static final class TileState
    {
        final int[] startHeight = new int[TILE_SIZE * TILE_SIZE];
        /** Only with Transform water. */
        final int[] startWater;
        /** In blocks. */
        final float[] change = new float[TILE_SIZE * TILE_SIZE];

        TileState(Tile tile, boolean water) {
            startWater = water ? new int[TILE_SIZE * TILE_SIZE] : null;
            for (int y = 0; y < TILE_SIZE; y++)
                for (int x = 0; x < TILE_SIZE; x++) {
                    startHeight[index(x, y)] = tile.getRawHeight(x, y);
                    if (water)
                        startWater[index(x, y)] = tile.getWaterLevel(x, y);
                }
        }
    }

    private final Dimension dimension;
    private final boolean applyTheme, transformWater;
    private final int minHeight, maxHeight;
    private final Map<Long, TileState> tiles = new HashMap<>();
    /**
     * The tile looked up last, null if it is off the map: brushes go tile by tile.
     */
    private TileState lastTile;
    private long lastKey;
    private boolean anyLookup;
    /** The largest changes so far, up and down, in height steps. */
    private int highest, lowest;
    /** Smooth's sums of heights and counts of positions, reused between ticks. */
    private double[] sums = {};
    private int[] counts = {};

    TerrainStroke(Dimension dimension, boolean applyTheme, boolean transformWater) {
        this.dimension = dimension;
        this.applyTheme = applyTheme;
        this.transformWater = transformWater;
        minHeight = dimension.getMinHeight();
        maxHeight = dimension.getMaxHeight() - 1;
    }

    /**
     * Raise/Lower: moves the terrain {@code strength} (0..1) of {@code blocks} up
     * (positive) or down (negative) from its own height, but not past
     * {@code limit}.
     */
    void move(int x, int y, float strength, float blocks, float limit) {
        TileState tile = tile(x, y);
        if (tile == null)
            return;
        float room = limit - height(tile, x, y);
        float step = blocks > 0 ? Math.min(blocks, room) : Math.max(blocks, room);
        if (blocks > 0 ? step > 0 : step < 0)
            change(tile, x, y, strength * step);
    }

    /**
     * Pulls the terrain {@code strength} (0..1) of the way to {@code target}.
     * {@link Direction#UP} only raises, {@link Direction#DOWN} only lowers.
     */
    void pull(int x, int y, float strength, float target, Direction direction) {
        TileState tile = tile(x, y);
        if (tile == null)
            return;
        float distance = target - height(tile, x, y);
        if ((direction == Direction.UP && distance <= 0) || (direction == Direction.DOWN && distance >= 0))
            return;
        change(tile, x, y, strength * distance);
    }

    /** The terrain with the stroke's fractions; NaN off the map. */
    float height(int x, int y) {
        TileState tile = tile(x, y);
        return tile == null ? Float.NaN : height(tile, x, y);
    }

    /** How far the stroke raised the terrain at most, in blocks; 0 if nowhere. */
    float highest() {
        return highest / STEPS;
    }

    /** How far the stroke lowered the terrain at most, in blocks: 0 or negative. */
    float lowest() {
        return lowest / STEPS;
    }

    /**
     * Smooth's targets: the average height of the 11 x 11 blocks around each
     * position of a square, counting only positions on the map.
     *
     * @return the averages, x first; NaN where there is no terrain at all
     */
    float[][] averages(int left, int top, int size) {
        int width = size + 2 * SMOOTH_REACH, stride = width + 1;
        if (sums.length < stride * stride) {
            sums = new double[stride * stride];
            counts = new int[stride * stride];
        }
        // sums[i, j]: everything before i across and before j down; the zeroes at
        // the edges are never written
        for (int i = 0; i < width; i++) {
            double sum = 0;
            int count = 0;
            for (int j = 0; j < width; j++) {
                float height = height(left - SMOOTH_REACH + i, top - SMOOTH_REACH + j);
                if (!Float.isNaN(height)) {
                    sum += height;
                    count++;
                }
                int at = (i + 1) * stride + j + 1;
                sums[at] = sums[at - stride] + sum;
                counts[at] = counts[at - stride] + count;
            }
        }
        int window = 2 * SMOOTH_REACH + 1;
        var averages = new float[size][size];
        for (int i = 0; i < size; i++)
            for (int j = 0; j < size; j++) {
                int a = i * stride + j, b = a + window, c = a + window * stride, d = c + window;
                averages[i][j] = (float) ((sums[d] - sums[b] - sums[c] + sums[a])
                        / (counts[d] - counts[b] - counts[c] + counts[a]));
            }
        return averages;
    }

    private float height(TileState tile, int x, int y) {
        int at = index(x, y);
        return tile.startHeight[at] / STEPS + minHeight + tile.change[at];
    }

    private void change(TileState tile, int x, int y, float blocks) {
        int at = index(x, y);
        int before = rounded(tile.change[at]);
        tile.change[at] += blocks;
        int steps = rounded(tile.change[at]);
        if (steps != before) {
            dimension.setRawHeightAt(x, y, tile.startHeight[at] + steps);
            highest = Math.max(highest, steps);
            lowest = Math.min(lowest, steps);
            if (transformWater)
                moveWater(tile, x, y, steps);
        }
        if (applyTheme)
            dimension.applyTheme(x, y);
    }

    /**
     * The water level follows the terrain's whole blocks, so the water depth stays.
     * The level stored under dry land moves too: a lowered dry position stays dry.
     */
    private void moveWater(TileState tile, int x, int y, int steps) {
        int at = index(x, y), water = tile.startWater[at];
        if (water == minHeight)
            return; // no water stored at all, as the Sponge leaves it
        int blocks = Math.round((tile.startHeight[at] + steps) / STEPS) - Math.round(tile.startHeight[at] / STEPS);
        int level = Math.clamp(water + blocks, minHeight, maxHeight);
        if (dimension.getWaterLevelAt(x, y) != level)
            dimension.setWaterLevelAt(x, y, level);
    }

    /** To the nearest height step, halves away from zero: the same up and down. */
    private static int rounded(float blocks) {
        return (int) (blocks * STEPS + (blocks < 0 ? -0.5f : 0.5f));
    }

    private TileState tile(int x, int y) {
        int tileX = x >> TILE_SIZE_BITS, tileY = y >> TILE_SIZE_BITS;
        long key = ((long) tileX << 32) | (tileY & 0xFFFFFFFFL);
        if (!anyLookup || key != lastKey) {
            lastTile = tiles.computeIfAbsent(key, missing -> {
                Tile tile = dimension.getTile(tileX, tileY);
                return tile == null ? null : new TileState(tile, transformWater);
            });
            lastKey = key;
            anyLookup = true;
        }
        return lastTile;
    }

    private static int index(int x, int y) {
        return (x & TILE_SIZE_MASK) | ((y & TILE_SIZE_MASK) << TILE_SIZE_BITS);
    }
}

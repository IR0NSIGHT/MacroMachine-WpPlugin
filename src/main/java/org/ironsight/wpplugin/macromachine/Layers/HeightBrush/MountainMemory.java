package org.ironsight.wpplugin.macromachine.Layers.HeightBrush;

import static org.pepsoft.worldpainter.Constants.TILE_SIZE;
import static org.pepsoft.worldpainter.Constants.TILE_SIZE_BITS;
import static org.pepsoft.worldpainter.Constants.TILE_SIZE_MASK;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.Positions;
import org.pepsoft.worldpainter.Dimension;

/**
 * The ground under the mountains and holes the Mountain mode made, so the
 * opposite mouse button can take them back. A position counts only while its
 * terrain is still what Mountain wrote: once undo or another tool changes it,
 * what is there now is its ground.
 */
final class MountainMemory
{
    private static final double STEPS = 256;
    private static final int NOTHING = -1;

    private static final class TileRecord
    {
        /** WorldPainter's raw heights: before Mountain, and as Mountain left it. */
        final int[] ground = new int[TILE_SIZE * TILE_SIZE], written = new int[TILE_SIZE * TILE_SIZE];
        /** With fractions: now, and after the tick that first covered the ground. */
        final double[] height = new double[TILE_SIZE * TILE_SIZE], entry = new double[TILE_SIZE * TILE_SIZE];

        TileRecord() {
            Arrays.fill(written, NOTHING);
        }
    }

    private final Dimension dimension;
    private final Map<Long, TileRecord> tiles = new HashMap<>();
    /** The tile looked up last: brushes go tile by tile. */
    private TileRecord lastTile;
    private long lastKey;

    MountainMemory(Dimension dimension) {
        this.dimension = dimension;
    }

    boolean isFor(Dimension dimension) {
        return this.dimension == dimension;
    }

    /** 1 on a mountain, -1 in a hole, 0 on ground. */
    int side(int x, int y) {
        TileRecord tile = record(x, y);
        return tile == null ? 0 : (int) Math.signum(tile.height[index(x, y)] - ground(x, y));
    }

    /** The terrain with the fractions Mountain gave it; NaN off the map. */
    double height(int x, int y) {
        TileRecord tile = record(x, y);
        if (tile != null)
            return tile.height[index(x, y)];
        return Positions.onMap(dimension, x, y) ? toHeight(dimension.getRawHeightAt(x, y)) : Double.NaN;
    }

    double ground(int x, int y) {
        TileRecord tile = record(x, y);
        return toHeight(tile == null ? dimension.getRawHeightAt(x, y) : tile.ground[index(x, y)]);
    }

    /** Where the mountain or hole began at this position. */
    double entry(int x, int y) {
        return record(x, y).entry[index(x, y)];
    }

    /**
     * Call before writing {@code height} to the terrain and {@link #written} after.
     */
    void build(int x, int y, double height) {
        int at = index(x, y);
        double ground = ground(x, y);
        boolean begins = side(x, y) != (int) Math.signum(height - ground);
        TileRecord tile = record(x, y);
        if (tile == null) {
            tile = tiles.computeIfAbsent(key(x, y), missing -> new TileRecord());
            lastTile = null;
            tile.ground[at] = dimension.getRawHeightAt(x, y);
        }
        if (begins)
            tile.entry[at] = height;
        tile.height[at] = height;
    }

    /** The terrain now is what Mountain made of it. */
    void written(int x, int y) {
        tiles.get(key(x, y)).written[index(x, y)] = dimension.getRawHeightAt(x, y);
    }

    /** The position is ground again. */
    void forget(int x, int y) {
        tiles.get(key(x, y)).written[index(x, y)] = NOTHING;
    }

    /** The tile's record if it still holds for this position, else null. */
    private TileRecord record(int x, int y) {
        long key = key(x, y);
        if (lastTile == null || key != lastKey) {
            lastTile = tiles.get(key);
            lastKey = key;
        }
        if (lastTile == null)
            return null;
        int written = lastTile.written[index(x, y)];
        return written != NOTHING && written == dimension.getRawHeightAt(x, y) ? lastTile : null;
    }

    private double toHeight(int raw) {
        return raw / STEPS + dimension.getMinHeight();
    }

    private static long key(int x, int y) {
        return ((long) (x >> TILE_SIZE_BITS) << 32) | ((y >> TILE_SIZE_BITS) & 0xFFFFFFFFL);
    }

    private static int index(int x, int y) {
        return (x & TILE_SIZE_MASK) | ((y & TILE_SIZE_MASK) << TILE_SIZE_BITS);
    }
}

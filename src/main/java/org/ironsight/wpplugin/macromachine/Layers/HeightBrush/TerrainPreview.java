package org.ironsight.wpplugin.macromachine.Layers.HeightBrush;

import static org.pepsoft.worldpainter.Constants.TILE_SIZE;
import static org.pepsoft.worldpainter.Constants.TILE_SIZE_BITS;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.HashMap;
import java.util.Map;
import org.pepsoft.worldpainter.Dimension;
import org.pepsoft.worldpainter.Tile;
import org.pepsoft.worldpainter.operations.Filter;

/**
 * A placed mountain on the real terrain while it is still being changed. It
 * remembers the ground below, so every change starts from there, and writes
 * only the positions whose height differs. WorldPainter's undo sees all of it
 * as one step, as long as nobody arms a save point in between.
 */
final class TerrainPreview
{
    /** WorldPainter's height steps per block. */
    private static final float STEPS = 256f;

    private static final class State
    {
        /** Raw heights: the ground, and what is there with the mountain. */
        final int[] ground = new int[TILE_SIZE * TILE_SIZE], shown;
        /** The brush filter's strength on the ground, or null without a filter. */
        final float[] filtered;

        State(Tile tile, int tileX, int tileY, Filter filter) {
            for (int y = 0, at = 0; y < TILE_SIZE; y++)
                for (int x = 0; x < TILE_SIZE; x++, at++)
                    ground[at] = tile.getRawHeight(x, y);
            shown = ground.clone();
            filtered = filter == null ? null : new float[ground.length];
            if (filter != null)
                for (int y = 0, at = 0; y < TILE_SIZE; y++)
                    for (int x = 0; x < TILE_SIZE; x++, at++)
                        filtered[at] = filter.modifyStrength((tileX << TILE_SIZE_BITS) + x,
                                (tileY << TILE_SIZE_BITS) + y, 1f);
        }
    }

    final Dimension dimension;
    final Filter filter;
    /** The tiles the mountain is on. */
    private final Map<Point, State> tiles = new HashMap<>();

    TerrainPreview(Dimension dimension, Filter filter) {
        this.dimension = dimension;
        this.filter = filter;
    }

    /** The terrain height without the mountain; the position is on the map. */
    float ground(int x, int y) {
        State state = tiles.get(new Point(x >> TILE_SIZE_BITS, y >> TILE_SIZE_BITS));
        return state == null
                ? dimension.getHeightAt(x, y)
                : state.ground[index(x & (TILE_SIZE - 1), y & (TILE_SIZE - 1))] / STEPS + dimension.getMinHeight();
    }

    /**
     * Shows the mountain here instead of where it was.
     *
     * @param shape
     *            null for none: only the ground
     * @param foot
     *            the height it rises from; NaN to add it to the terrain instead
     * @param strength
     *            its height in blocks, negative for a hole
     */
    void show(PlacedMountain shape, double foot, int strength) {
        Rectangle area = shape == null ? new Rectangle() : shape.bounds();
        if (!area.isEmpty())
            for (int tileY = area.y >> TILE_SIZE_BITS; tileY <= area.y + area.height >> TILE_SIZE_BITS; tileY++)
                for (int tileX = area.x >> TILE_SIZE_BITS; tileX <= area.x + area.width >> TILE_SIZE_BITS; tileX++) {
                    Tile tile = dimension.getTile(tileX, tileY);
                    if (tile != null && !tiles.containsKey(new Point(tileX, tileY)))
                        tiles.put(new Point(tileX, tileY), new State(tile, tileX, tileY, filter));
                }
        dimension.setEventsInhibited(true);
        try {
            tiles.entrySet().removeIf(entry -> {
                Point at = entry.getKey();
                State state = entry.getValue();
                int left = at.x << TILE_SIZE_BITS, top = at.y << TILE_SIZE_BITS;
                boolean covered = area.intersects(left, top, TILE_SIZE, TILE_SIZE);
                for (int y = 0, i = 0; y < TILE_SIZE; y++)
                    for (int x = 0; x < TILE_SIZE; x++, i++) {
                        int height = state.ground[i];
                        double share = covered ? shape.share(left + x, top + y) : 0;
                        if (share > 0)
                            height += raised(state, i, foot, strength, share);
                        if (height != state.shown[i]) {
                            state.shown[i] = height;
                            dimension.setRawHeightAt(left + x, top + y, height);
                        }
                    }
                return !covered; // it is ground again
            });
        } finally {
            dimension.setEventsInhibited(false);
        }
    }

    private int raised(State state, int i, double foot, int strength, double share) {
        double ground = state.ground[i] / STEPS + dimension.getMinHeight();
        // cut off where the map ends
        double change = Math.clamp(
                Double.isNaN(foot)
                        ? ground + strength * share
                        : HeightBrush.goal(ground, foot, foot + strength, share, strength < 0),
                dimension.getMinHeight(), dimension.getMaxHeight() - 1) - ground;
        if (strength < 0 ? change >= 0 : change <= 0)
            return 0;
        return (int) Math.round(change * (state.filtered == null ? 1 : state.filtered[i]) * STEPS);
    }

    /** The terrain as it was before. */
    void restore() {
        adoptChanges();
        show(null, 0, 0);
    }

    /**
     * Where something else changed the terrain since, as a macro or WorldPainter's
     * undo, its height now is the ground. Call before {@link #ground} and
     * {@link #show}, which would overwrite it.
     */
    void adoptChanges() {
        tiles.entrySet().removeIf(entry -> {
            int tileX = entry.getKey().x, tileY = entry.getKey().y;
            Tile tile = dimension.getTile(tileX, tileY);
            if (tile == null)
                return true;
            State state = entry.getValue();
            for (int y = 0, i = 0; y < TILE_SIZE; y++)
                for (int x = 0; x < TILE_SIZE; x++, i++) {
                    int height = tile.getRawHeight(x, y);
                    if (height != state.shown[i]) {
                        state.ground[i] = state.shown[i] = height;
                        if (filter != null)
                            state.filtered[i] = filter.modifyStrength((tileX << TILE_SIZE_BITS) + x,
                                    (tileY << TILE_SIZE_BITS) + y, 1f);
                    }
                }
            return false;
        });
    }

    /**
     * The dimension's terrain and layers for the new heights, where they changed.
     */
    void applyTheme() {
        dimension.setEventsInhibited(true);
        try {
            tiles.forEach((at, state) -> {
                for (int i = 0; i < state.shown.length; i++)
                    if (state.shown[i] != state.ground[i])
                        dimension.applyTheme((at.x << TILE_SIZE_BITS) + i % TILE_SIZE,
                                (at.y << TILE_SIZE_BITS) + i / TILE_SIZE);
            });
        } finally {
            dimension.setEventsInhibited(false);
        }
    }

    private static int index(int x, int y) {
        return y * TILE_SIZE + x;
    }
}

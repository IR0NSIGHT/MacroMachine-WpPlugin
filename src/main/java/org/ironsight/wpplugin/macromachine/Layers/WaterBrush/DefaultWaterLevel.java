package org.ironsight.wpplugin.macromachine.Layers.WaterBrush;

import static org.pepsoft.worldpainter.Constants.TILE_SIZE;
import static org.pepsoft.worldpainter.Constants.TILE_SIZE_BITS;

import java.util.List;
import java.util.TreeMap;
import java.util.UUID;
import org.ironsight.wpplugin.macromachine.operations.ActionType;
import org.ironsight.wpplugin.macromachine.operations.MappingAction;
import org.ironsight.wpplugin.macromachine.operations.MappingPoint;
import org.ironsight.wpplugin.macromachine.operations.ValueProviders.ActionFilterIO;
import org.ironsight.wpplugin.macromachine.operations.ValueProviders.AlwaysIO;
import org.ironsight.wpplugin.macromachine.operations.ValueProviders.WaterHeightAbsoluteIO;
import org.pepsoft.util.ProgressReceiver;
import org.pepsoft.util.ProgressReceiver.OperationCancelled;
import org.pepsoft.worldpainter.Dimension;
import org.pepsoft.worldpainter.HeightMapTileFactory;
import org.pepsoft.worldpainter.Tile;

/**
 * The dimension's default water level (WorldPainter keeps it in the theme of a
 * {@link HeightMapTileFactory}) and the Water Brush operation that sets it,
 * optionally moving the existing water along.
 */
public final class DefaultWaterLevel
{
    /** WorldPainter's own fallback where a dimension has no default water level. */
    static final int FALLBACK = 62;

    private DefaultWaterLevel() {
    }

    static boolean isEditable(Dimension dimension) {
        return dimension != null && dimension.getTileFactory() instanceof HeightMapTileFactory;
    }

    public static int of(Dimension dimension) {
        return isEditable(dimension) ? ((HeightMapTileFactory) dimension.getTileFactory()).getWaterHeight() : FALLBACK;
    }

    /**
     * Sets the default water level; the existing water stays (see
     * {@link #moveWater}). The setting is not part of WorldPainter's undo.
     */
    static void set(Dimension dimension, int newLevel) {
        ((HeightMapTileFactory) dimension.getTileFactory()).setWaterHeight(newLevel);
    }

    /**
     * Moves the map's water from the old default water level to the new one: when
     * it rises every position gets at least the new level (the sea rises
     * everywhere); when it falls only positions at exactly the old level go down to
     * the new one. Both run as built-in MacroMachine actions over every tile; the
     * caller arms the undo save point afterwards.
     *
     * @param progress
     *            receives the share of tiles done, or {@code null}
     */
    static void moveWater(Dimension dimension, int oldLevel, int newLevel, ProgressReceiver progress)
            throws OperationCancelled {
        if (newLevel == oldLevel)
            return;
        int min = dimension.getMinHeight(), max = dimension.getMaxHeight() - 1;
        applyToAllPositions(dimension,
                newLevel > oldLevel ? raiseAction(newLevel, min, max) : lowerAction(oldLevel, newLevel, min, max),
                progress);
    }

    /** Water level = max(water level, {@code newLevel}) at every position. */
    static MappingAction raiseAction(int newLevel, int min, int max) {
        return new MappingAction(AlwaysIO.instance, new WaterHeightAbsoluteIO(min, max),
                new MappingPoint[]{new MappingPoint(0, newLevel)}, ActionType.AT_LEAST, "Raise the sea",
                "Every position gets at least the new default water level", UUID.randomUUID());
    }

    /**
     * Water level {@code oldLevel} becomes {@code newLevel}; every other level
     * stays (identity on both sides of the old level).
     */
    static MappingAction lowerAction(int oldLevel, int newLevel, int min, int max) {
        // input -> output; the old level's point is put last so it wins at the range
        // ends
        var points = new TreeMap<Integer, Integer>();
        for (int level : new int[]{min, oldLevel - 1, oldLevel + 1, max})
            if (level >= min && level <= max)
                points.put(level, level);
        points.put(oldLevel, newLevel);
        var io = new WaterHeightAbsoluteIO(min, max);
        return new MappingAction(io, io,
                points.entrySet()
                        .stream()
                        .map(point -> new MappingPoint(point.getKey(), point.getValue()))
                        .toArray(MappingPoint[]::new),
                ActionType.SET, "Lower the sea", "Positions at the old default water level go down to the new one",
                UUID.randomUUID());
    }

    private static void applyToAllPositions(Dimension dimension, MappingAction action, ProgressReceiver progress)
            throws OperationCancelled {
        // a filter that was never prepared passes every position
        var passAll = new ActionFilterIO();
        List<Tile> tiles = List.copyOf(dimension.getTiles());
        dimension.setEventsInhibited(true);
        try {
            for (int i = 0; i < tiles.size(); i++) {
                Tile tile = tiles.get(i);
                int tileX = tile.getX() << TILE_SIZE_BITS, tileY = tile.getY() << TILE_SIZE_BITS;
                for (int y = 0; y < TILE_SIZE; y++)
                    for (int x = 0; x < TILE_SIZE; x++)
                        action.applyToPoint(dimension, tileX + x, tileY + y, passAll);
                if (progress != null)
                    progress.setProgress((float) (i + 1) / tiles.size());
            }
        } finally {
            dimension.setEventsInhibited(false);
        }
    }
}

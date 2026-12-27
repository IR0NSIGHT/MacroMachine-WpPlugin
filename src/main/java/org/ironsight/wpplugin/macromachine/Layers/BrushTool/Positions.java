package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import static org.pepsoft.worldpainter.Constants.TILE_SIZE_BITS;

import org.pepsoft.worldpainter.Dimension;

/** What is at a position of the map. */
public final class Positions
{
    private Positions() {
    }

    /**
     * Whether the position is on the map: off it, WorldPainter reports heights and
     * water levels far below the world.
     */
    public static boolean onMap(Dimension dimension, int x, int y) {
        return dimension.getTile(x >> TILE_SIZE_BITS, y >> TILE_SIZE_BITS) != null;
    }

    public static boolean isWet(Dimension dimension, int x, int y) {
        return dimension.getWaterLevelAt(x, y) > dimension.getIntHeightAt(x, y);
    }
}

package org.ironsight.wpplugin.macromachine.Layers.WaterBrush;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Rectangle;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.Direction;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.Positions;
import org.ironsight.wpplugin.macromachine.Layers.WaterBrush.WaterStroke.Fluid;
import org.ironsight.wpplugin.macromachine.operations.ValueProviders.TestDimension;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pepsoft.worldpainter.DefaultPlugin;
import org.pepsoft.worldpainter.Dimension;
import org.pepsoft.worldpainter.Terrain;
import org.pepsoft.worldpainter.layers.FloodWithLava;

class WaterStrokeTest
{
    static final int MIN = -64, TERRAIN = 70;

    /** Flat terrain at 70, stored water level 62 everywhere: dry land. */
    static Dimension dryLand() {
        return TestDimension.createDimension(new TestDimension.DimensionParams(new Rectangle(0, 0, 128, 128), MIN, 320,
                TERRAIN, 1, 62, DefaultPlugin.JAVA_ANVIL_1_19, Terrain.GRASS));
    }

    private Dimension dimension;

    @BeforeEach
    void setUp() {
        dimension = dryLand();
    }

    private boolean lava(int x, int y) {
        return dimension.getBitLayerValueAt(FloodWithLava.INSTANCE, x, y);
    }

    /**
     * One Raise/Lower tick with the cursor on {@code (cx, cy)}, full brush strength
     * on the cursor and on {@code positions} ({x, y} pairs).
     */
    private static void raiseLower(WaterStroke stroke, int cx, int cy, float blocks, boolean lower,
            int[]... positions) {
        float level = stroke.raiseLowerLevel(cx, cy, blocks, lower);
        var direction = lower ? Direction.DOWN : Direction.UP;
        stroke.flatten(cx, cy, 1f, level, direction);
        for (int[] position : positions)
            stroke.flatten(position[0], position[1], 1f, level, direction);
    }

    @Test
    void raisingDryLandStartsAtTheTerrainUnderTheCursor() {
        raiseLower(new WaterStroke(dimension, Fluid.KEEP, false), 10, 10, 1f, false);
        assertEquals(TERRAIN + 1, dimension.getWaterLevelAt(10, 10), "one block of water, not 62 + 1");
    }

    @Test
    void raisedWaterIsLevelWithTheCursorNotWithEachPositionsTerrain() {
        dimension.setHeightAt(11, 10, 65); // lower, still dry
        dimension.setWaterLevelAt(12, 10, 80); // higher water
        raiseLower(new WaterStroke(dimension, Fluid.KEEP, false), 10, 10, 2f, false, new int[]{11, 10},
                new int[]{12, 10});
        assertEquals(TERRAIN + 2, dimension.getWaterLevelAt(10, 10));
        assertEquals(TERRAIN + 2, dimension.getWaterLevelAt(11, 10), "level with the cursor, not 65 + 2");
        assertEquals(80, dimension.getWaterLevelAt(12, 10), "raising never lowers higher water");
    }

    @Test
    void loweringPullsOnlyHigherWaterDownToTheCursorLevel() {
        dimension.setWaterLevelAt(10, 10, 75);
        dimension.setWaterLevelAt(11, 10, 73);
        raiseLower(new WaterStroke(dimension, Fluid.KEEP, false), 10, 10, 1f, true, new int[]{11, 10});
        assertEquals(74, dimension.getWaterLevelAt(10, 10));
        assertEquals(73, dimension.getWaterLevelAt(11, 10), "lowering never raises lower water");
    }

    @Test
    void fractionsAddUpWithinAStrokeAndAreDroppedAfterIt() {
        var stroke = new WaterStroke(dimension, Fluid.KEEP, false);
        raiseLower(stroke, 10, 10, 0.2f, false);
        raiseLower(stroke, 10, 10, 0.2f, false);
        assertFalse(Positions.isWet(dimension, 10, 10), "0.4 blocks round to nothing");
        raiseLower(stroke, 10, 10, 0.2f, false);
        assertEquals(TERRAIN + 1, dimension.getWaterLevelAt(10, 10), "0.6 blocks round to one");

        raiseLower(new WaterStroke(dimension, Fluid.KEEP, false), 10, 10, 0.2f, false);
        assertEquals(TERRAIN + 1, dimension.getWaterLevelAt(10, 10), "the next stroke starts at the stored level");
    }

    @Test
    void loweringToTheTerrainRemovesWaterAndLavaCompletely() {
        dimension.setWaterLevelAt(10, 10, 75);
        dimension.setBitLayerValueAt(FloodWithLava.INSTANCE, 10, 10, true);
        raiseLower(new WaterStroke(dimension, Fluid.KEEP, false), 10, 10, 5f, true);
        assertEquals(MIN, dimension.getWaterLevelAt(10, 10));
        assertFalse(lava(10, 10));
    }

    @Test
    void loweringDryLandChangesNothing() {
        raiseLower(new WaterStroke(dimension, Fluid.KEEP, false), 10, 10, 5f, true);
        assertEquals(62, dimension.getWaterLevelAt(10, 10));
    }

    @Test
    void levelPullsWaterAndDryLandToTheTarget() {
        dimension.setWaterLevelAt(10, 10, 75);
        var stroke = new WaterStroke(dimension, Fluid.KEEP, false);
        stroke.flatten(10, 10, 1f, 72, Direction.BOTH);
        stroke.flatten(20, 20, 1f, 72, Direction.BOTH);
        assertEquals(72, dimension.getWaterLevelAt(10, 10));
        assertEquals(72, dimension.getWaterLevelAt(20, 20));
    }

    @Test
    void flattenMovesPartOfTheWayAtPartialStrength() {
        dimension.setWaterLevelAt(10, 10, 80);
        var stroke = new WaterStroke(dimension, Fluid.KEEP, false);
        stroke.flatten(10, 10, 0.5f, 72, Direction.BOTH);
        assertEquals(76, dimension.getWaterLevelAt(10, 10));
        stroke.flatten(10, 10, 0.5f, 72, Direction.BOTH);
        assertEquals(74, dimension.getWaterLevelAt(10, 10));
    }

    @Test
    void upOnlyRaisesAndDownOnlyLowers() {
        dimension.setWaterLevelAt(10, 10, 75);
        dimension.setWaterLevelAt(20, 20, 71);
        var up = new WaterStroke(dimension, Fluid.KEEP, false);
        up.flatten(10, 10, 1f, 72, Direction.UP);
        up.flatten(20, 20, 1f, 72, Direction.UP);
        assertEquals(75, dimension.getWaterLevelAt(10, 10));
        assertEquals(72, dimension.getWaterLevelAt(20, 20));

        dimension.setWaterLevelAt(20, 20, 71);
        var down = new WaterStroke(dimension, Fluid.KEEP, false);
        down.flatten(10, 10, 1f, 72, Direction.DOWN);
        down.flatten(20, 20, 1f, 72, Direction.DOWN);
        assertEquals(72, dimension.getWaterLevelAt(10, 10));
        assertEquals(71, dimension.getWaterLevelAt(20, 20));
    }

    @Test
    void flatteningBelowTheTerrainDriesThePosition() {
        dimension.setWaterLevelAt(10, 10, 75);
        new WaterStroke(dimension, Fluid.KEEP, false).flatten(10, 10, 1f, 65, Direction.BOTH);
        assertEquals(MIN, dimension.getWaterLevelAt(10, 10));
    }

    @Test
    void flatWaterOverSlopedTerrainIsLevel() {
        dimension.setHeightAt(30, 30, 60);
        dimension.setHeightAt(31, 30, 66);
        var flatten = new WaterStroke(dimension, Fluid.KEEP, false);
        flatten.flatten(30, 30, 1f, 68, Direction.BOTH);
        flatten.flatten(31, 30, 1f, 68, Direction.BOTH);
        assertEquals(68, dimension.getWaterLevelAt(30, 30));
        assertEquals(68, dimension.getWaterLevelAt(31, 30));
    }

    @Test
    void fluidSwitchSetsTheTypeOfBrushedWaterAndKeepLeavesIt() {
        raiseLower(new WaterStroke(dimension, Fluid.LAVA, false), 10, 10, 1f, false);
        assertTrue(lava(10, 10), "Lava floods dry land with lava");

        dimension.setWaterLevelAt(20, 20, 75);
        dimension.setBitLayerValueAt(FloodWithLava.INSTANCE, 20, 20, true);
        raiseLower(new WaterStroke(dimension, Fluid.KEEP, false), 20, 20, 1f, false);
        assertTrue(lava(20, 20), "Keep leaves lava lava");

        new WaterStroke(dimension, Fluid.WATER, false).flatten(20, 20, 1f, 72, Direction.UP);
        assertFalse(lava(20, 20), "Water turns wet positions under the brush to water, even if their level stays");
    }

    @Test
    void keepGrowsALavaLakeWithLavaAndALakeWithWater() {
        dimension.setWaterLevelAt(20, 20, 75);
        dimension.setBitLayerValueAt(FloodWithLava.INSTANCE, 20, 20, true);
        dimension.setBitLayerValueAt(FloodWithLava.INSTANCE, 30, 30, true); // left from lava that dried up
        dimension.setWaterLevelAt(40, 40, 75);
        raiseLower(new WaterStroke(dimension, Fluid.KEEP, WaterStroke.lavaAt(dimension, 20, 20)), 20, 20, 1f, false,
                new int[]{21, 20});
        assertTrue(lava(21, 20), "new fluid at a lava lake is lava");
        raiseLower(new WaterStroke(dimension, Fluid.KEEP, WaterStroke.lavaAt(dimension, 40, 40)), 40, 40, 1f, false,
                new int[]{30, 30});
        assertFalse(lava(30, 30), "new fluid at a water lake is water, whatever the dry position held");
    }
}

package org.ironsight.wpplugin.macromachine.Layers.WaterBrush;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pepsoft.worldpainter.Dimension;

class DefaultWaterLevelTest
{
    private Dimension dimension;

    /**
     * Terrain 70 with a sea column (terrain 50, water at the default 62), a lake
     * above the default (75) and water one block above and below the default.
     */
    @BeforeEach
    void setUp() {
        dimension = WaterStrokeTest.dryLand();
        for (int x : new int[]{10, 20, 30, 40})
            dimension.setHeightAt(x, 10, 50);
        dimension.setWaterLevelAt(20, 10, 75);
        dimension.setWaterLevelAt(30, 10, 63);
        dimension.setWaterLevelAt(40, 10, 61);
    }

    @Test
    void changingTheDefaultAloneMovesNoWater() {
        DefaultWaterLevel.set(dimension, 66, false);
        assertEquals(66, DefaultWaterLevel.of(dimension));
        assertEquals(62, dimension.getWaterLevelAt(10, 10));
    }

    @Test
    void raisingWithTheWaterGivesEveryColumnAtLeastTheNewLevel() {
        DefaultWaterLevel.set(dimension, 66, true);
        assertEquals(66, dimension.getWaterLevelAt(10, 10), "the sea rises");
        assertEquals(66, dimension.getWaterLevelAt(30, 10), "water between old and new level rises too");
        assertEquals(66, dimension.getWaterLevelAt(50, 50), "dry land gets the level (still dry under terrain 70)");
        assertEquals(75, dimension.getWaterLevelAt(20, 10), "a higher lake stays");
    }

    @Test
    void loweringWithTheWaterMovesOnlyWaterAtTheOldLevel() {
        DefaultWaterLevel.set(dimension, 55, true);
        assertEquals(55, DefaultWaterLevel.of(dimension));
        assertEquals(55, dimension.getWaterLevelAt(10, 10), "the sea falls");
        assertEquals(63, dimension.getWaterLevelAt(30, 10));
        assertEquals(61, dimension.getWaterLevelAt(40, 10));
        assertEquals(75, dimension.getWaterLevelAt(20, 10));
    }

    @Test
    void lowerActionMapsOnlyTheOldLevel() {
        int min = -64, max = 319;
        for (int old : new int[]{max, 62, min + 1}) {
            var action = DefaultWaterLevel.lowerAction(old, min, min, max);
            for (int level = min; level <= max; level++)
                assertEquals(level == old ? min : level, action.map(level), "old " + old + ", level " + level);
        }
    }
}

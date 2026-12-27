package org.ironsight.wpplugin.macromachine.Layers.WaterBrush;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Point;
import java.awt.event.KeyEvent;
import javax.swing.SwingUtilities;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.Positions;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.TestMapView;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pepsoft.worldpainter.Dimension;
import org.pepsoft.worldpainter.brushes.SymmetricBrush;
import org.pepsoft.worldpainter.layers.FloodWithLava;

/**
 * Strokes, and typing a number over the map as in the other MacroMachine map
 * tools.
 */
class WaterBrushTest
{
    private Dimension dimension;
    private TestMapView view;
    private WaterBrush brush;

    @BeforeEach
    void setUp() throws Exception {
        dimension = WaterStrokeTest.dryLand();
        view = new TestMapView(dimension);
        brush = new WaterBrush();
        SwingUtilities.invokeAndWait(() -> {
            brush.setView(view);
            brush.setBrush(SymmetricBrush.COSINE_CIRCLE.clone());
            brush.setRadius(6);
            brush.setLevel(1f);
            try {
                brush.setActive(true);
            } catch (Exception exception) {
                throw new AssertionError(exception);
            }
            brush.hover(new Point(10, 10));
        });
    }

    @AfterEach
    void tearDown() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                brush.setActive(false);
            } catch (Exception exception) {
                throw new AssertionError(exception);
            }
        });
    }

    private void type(int... keys) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (int key : keys) {
                char character = key >= KeyEvent.VK_0 && key <= KeyEvent.VK_9 ? (char) key : KeyEvent.CHAR_UNDEFINED;
                brush.dispatchKeyEvent(
                        new KeyEvent(view, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, key, character));
                if (character != KeyEvent.CHAR_UNDEFINED)
                    brush.dispatchKeyEvent(new KeyEvent(view, KeyEvent.KEY_TYPED, System.currentTimeMillis(), 0,
                            KeyEvent.VK_UNDEFINED, character));
            }
        });
    }

    @Test
    void autoIsOnAtFirst() {
        assertTrue(brush.autoTarget());
    }

    @Test
    void settingsSurviveSwitchingTools() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            brush.setMode(WaterBrush.Mode.SET_DEPTH);
            brush.setFluid(WaterStroke.Fluid.LAVA);
            brush.setTarget(80);
            brush.setDepth(6);
            brush.setAutoTarget(false);
            try {
                brush.setActive(false);
                brush.setActive(true);
            } catch (Exception exception) {
                throw new AssertionError(exception);
            }
        });
        assertEquals(WaterBrush.Mode.SET_DEPTH, brush.mode());
        assertEquals(WaterStroke.Fluid.LAVA, brush.fluid());
        assertEquals(80, brush.target());
        assertEquals(6, brush.depth());
        assertFalse(brush.autoTarget());
    }

    @Test
    void typingInFlattenSetsTheTarget() throws Exception {
        SwingUtilities.invokeAndWait(() -> brush.setMode(WaterBrush.Mode.FLATTEN));
        type(KeyEvent.VK_7, KeyEvent.VK_6, KeyEvent.VK_ENTER);
        assertEquals(76, brush.target());
    }

    @Test
    void tabCyclesAllFourModes() throws Exception {
        type(KeyEvent.VK_TAB);
        assertEquals(WaterBrush.Mode.FLATTEN, brush.mode());
        type(KeyEvent.VK_TAB);
        assertEquals(WaterBrush.Mode.FLATTEN_UP_DOWN, brush.mode());
        type(KeyEvent.VK_7, KeyEvent.VK_1, KeyEvent.VK_ENTER);
        assertEquals(71, brush.target(), "Flatten up/down takes a typed target too");
        type(KeyEvent.VK_TAB);
        assertEquals(WaterBrush.Mode.SET_DEPTH, brush.mode());
        type(KeyEvent.VK_TAB);
        assertEquals(WaterBrush.Mode.RAISE_LOWER, brush.mode());
    }

    @Test
    void typingInSetDepthSetsTheDepthNotTheTarget() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            brush.setTarget(62);
            brush.setMode(WaterBrush.Mode.SET_DEPTH);
        });
        type(KeyEvent.VK_5);
        assertTrue(brush.header().startsWith("Water depth: 5"), brush.header());
        type(KeyEvent.VK_ENTER);
        assertEquals(5, brush.depth());
        assertEquals(62, brush.target());
    }

    @Test
    void setDepthPutsTheWaterTheDepthAboveTheTerrainAtEachPosition() throws Exception {
        dimension.setHeightAt(11, 10, 66); // lower terrain: the water follows it
        SwingUtilities.invokeAndWait(() -> {
            brush.setMode(WaterBrush.Mode.SET_DEPTH);
            brush.setDepth(4);
            brush.setLevel(0.05f); // the intensity is not part of the cutoff
        });
        tick(10, 10, false, true);
        assertEquals(WaterStrokeTest.TERRAIN + 4, dimension.getWaterLevelAt(10, 10));
        assertEquals(66 + 4, dimension.getWaterLevelAt(11, 10));
        assertFalse(Positions.isWet(dimension, 15, 10), "the brush's weak edge stays as it was");
    }

    @Test
    void rightClickInSetDepthDriesThePositionsLikeTheSponge() throws Exception {
        dimension.setWaterLevelAt(10, 10, 75);
        dimension.setBitLayerValueAt(FloodWithLava.INSTANCE, 10, 10, true);
        dimension.setWaterLevelAt(15, 10, 75); // the brush's weak edge
        SwingUtilities.invokeAndWait(() -> {
            brush.setMode(WaterBrush.Mode.SET_DEPTH);
            brush.setDepth(4);
        });
        tick(10, 10, true, true);
        assertFalse(Positions.isWet(dimension, 10, 10));
        assertFalse(dimension.getBitLayerValueAt(FloodWithLava.INSTANCE, 10, 10), "no lava stays hidden");
        assertEquals(75, dimension.getWaterLevelAt(15, 10));
        assertEquals(4, brush.depth(), "right click keeps the depth for the next left click");
    }

    @Test
    void escapeRestoresTheTargetBeforeTyping() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            brush.setMode(WaterBrush.Mode.FLATTEN);
            brush.setTarget(62);
        });
        type(KeyEvent.VK_9, KeyEvent.VK_ESCAPE);
        assertEquals(62, brush.target());
    }

    @Test
    void typingInRaiseLowerChangesNothing() throws Exception {
        SwingUtilities.invokeAndWait(() -> brush.setTarget(62));
        type(KeyEvent.VK_7, KeyEvent.VK_6, KeyEvent.VK_ENTER);
        assertEquals(62, brush.target());
        assertEquals(WaterBrush.Mode.RAISE_LOWER, brush.mode());
    }

    @Test
    void typingIntoTheOpenPanelAndEnterSetsTheDefaultWaterLevel() throws Exception {
        SwingUtilities.invokeAndWait(brush::openDefaultWaterLevel);
        type(KeyEvent.VK_7, KeyEvent.VK_0, KeyEvent.VK_ENTER);
        assertEquals(70, DefaultWaterLevel.of(dimension));
        assertNull(brush.operationPanel(), "Enter applied and closed the panel");
    }

    /** One tick of a stroke at full intensity, as WorldPainter's timer runs it. */
    private void tick(int x, int y, boolean inverse, boolean first) throws Exception {
        SwingUtilities.invokeAndWait(() -> brush.tick(x, y, inverse, first, 1f));
    }

    private void flattenWithAuto(int target) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            brush.setMode(WaterBrush.Mode.FLATTEN);
            brush.setTarget(target);
            brush.setAutoTarget(true);
        });
    }

    @Test
    void aLoweringStrokeStartingOffTheMapChangesNoWater() throws Exception {
        dimension.setWaterLevelAt(0, 10, 75); // within the radius of the off-map cursor
        tick(-3, 10, true, true);
        tick(-3, 10, true, false);
        assertEquals(75, dimension.getWaterLevelAt(0, 10));
    }

    @Test
    void raiseLowerSkipsTicksWithTheCursorOffTheMap() throws Exception {
        for (int x = 0; x <= 3; x++)
            dimension.setWaterLevelAt(x, 10, 75);
        tick(3, 10, true, true); // lowers towards 71 from the lake's surface
        tick(-3, 10, true, false); // dragged off the map: no surface to lower from
        assertTrue(Positions.isWet(dimension, 0, 10), "the lake edge is lowered, not drained");
    }

    @Test
    void anAutoFlattenStrokeStartingOffTheMapKeepsTheTarget() throws Exception {
        dimension.setWaterLevelAt(0, 10, 75);
        flattenWithAuto(72);
        tick(-3, 10, false, true);
        assertEquals(72, brush.target());
        assertEquals(75, dimension.getWaterLevelAt(0, 10));
    }

    @Test
    void rightClickInFlattenLeavesAutosTarget() throws Exception {
        dimension.setWaterLevelAt(10, 10, 75);
        flattenWithAuto(72);
        tick(10, 10, true, true);
        assertEquals(72, brush.target());
        assertEquals(75, dimension.getWaterLevelAt(10, 10));
    }

    @Test
    void aPickedTargetTurnsAutoOffSoTheNextStrokeKeepsIt() throws Exception {
        dimension.setWaterLevelAt(10, 10, 75);
        flattenWithAuto(62);
        SwingUtilities.invokeAndWait(() -> brush.pick(72, "terrain"));
        assertFalse(brush.autoTarget());
        tick(10, 10, false, true);
        assertEquals(72, brush.target());
        assertEquals(72, dimension.getWaterLevelAt(10, 10), "the stroke flattened to the picked target");
    }

    @Test
    void aStrokeKeepsTheTypedTargetAndEndsTyping() throws Exception {
        SwingUtilities.invokeAndWait(() -> brush.setMode(WaterBrush.Mode.FLATTEN));
        type(KeyEvent.VK_7, KeyEvent.VK_6);
        tick(10, 10, false, true);
        SwingUtilities.invokeAndWait(brush::finished);
        assertEquals(76, brush.target());
        type(KeyEvent.VK_7, KeyEvent.VK_0, KeyEvent.VK_ENTER);
        assertEquals(70, brush.target(), "the next number starts afresh, not 7670");
    }

    @Test
    void escapeRestoresAutoWithTheTarget() throws Exception {
        flattenWithAuto(62);
        type(KeyEvent.VK_7);
        assertFalse(brush.autoTarget(), "typing a target turns Auto off");
        type(KeyEvent.VK_ESCAPE);
        assertTrue(brush.autoTarget());
        assertEquals(62, brush.target());
    }

    @Test
    void anOutOfRangeTargetShowsTheHeightItIsKeptTo() throws Exception {
        SwingUtilities.invokeAndWait(() -> brush.setMode(WaterBrush.Mode.FLATTEN));
        type(KeyEvent.VK_9, KeyEvent.VK_9, KeyEvent.VK_9);
        assertEquals(319, brush.target());
        assertTrue(brush.header().endsWith("→ Y 319"), brush.header());
    }

    @Test
    void tabLeavesTheModeWhileThePanelIsOpen() throws Exception {
        SwingUtilities.invokeAndWait(brush::openDefaultWaterLevel);
        type(KeyEvent.VK_TAB);
        assertEquals(WaterBrush.Mode.RAISE_LOWER, brush.mode());
    }

    @Test
    void switchingToolsDropsAnUnfinishedTypedTarget() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            brush.setMode(WaterBrush.Mode.FLATTEN);
            brush.setTarget(62);
        });
        type(KeyEvent.VK_7);
        SwingUtilities.invokeAndWait(() -> {
            try {
                brush.setActive(false);
                brush.setActive(true);
            } catch (Exception exception) {
                throw new AssertionError(exception);
            }
        });
        assertEquals(62, brush.target());
        assertNull(brush.header(), "no number is being typed any more");
    }
}

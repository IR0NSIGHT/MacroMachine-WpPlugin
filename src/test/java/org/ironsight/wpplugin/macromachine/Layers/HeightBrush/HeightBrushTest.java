package org.ironsight.wpplugin.macromachine.Layers.HeightBrush;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.Component;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.image.BufferedImage;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.WindowEvent;
import java.util.Arrays;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.JFrame;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.MenuSelectionManager;
import javax.swing.SwingUtilities;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.BrushTool;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.Positions;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.TestMapView;
import org.ironsight.wpplugin.macromachine.operations.ValueProviders.TestDimension;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.pepsoft.worldpainter.App;
import org.pepsoft.worldpainter.DefaultPlugin;
import org.pepsoft.util.undo.UndoManager;
import org.pepsoft.worldpainter.Dimension;
import org.pepsoft.worldpainter.Terrain;
import org.pepsoft.worldpainter.brushes.AbstractBrush;
import org.pepsoft.worldpainter.brushes.BrushShape;
import java.util.concurrent.atomic.AtomicInteger;
import java.awt.Container;
import org.ironsight.wpplugin.macromachine.Gui.OperationPanel;
import java.io.File;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.io.TempDir;
import org.pepsoft.worldpainter.brushes.BitmapBrush;
import org.pepsoft.worldpainter.brushes.RotatedBrush;
import org.pepsoft.worldpainter.brushes.SymmetricBrush;
import org.pepsoft.worldpainter.operations.MouseOrTabletOperation;
import org.pepsoft.worldpainter.layers.FloodWithLava;
import org.pepsoft.worldpainter.panels.DefaultFilter;

/** Strokes of the Height Brush as WorldPainter's timer runs them. */
class HeightBrushTest
{
    private static final int MIN = -64, SIZE = 128, TERRAIN = 70, WATER = 62;
    /** Five seconds of holding the mouse button. */
    private static final int FIVE_SECONDS = 50;

    private Dimension dimension;
    private TestMapView view;
    private HeightBrush brush;

    /** Flat terrain at 70, stored water level 62 everywhere: dry land. */
    @BeforeEach
    void setUp() throws Exception {
        dimension = TestDimension.createDimension(new TestDimension.DimensionParams(new Rectangle(0, 0, SIZE, SIZE),
                MIN, 320, TERRAIN, 1, WATER, DefaultPlugin.JAVA_ANVIL_1_19, Terrain.GRASS));
        view = new TestMapView(dimension);
        brush = new HeightBrush();
        SwingUtilities.invokeAndWait(() -> {
            brush.setView(view);
            brush.setBrush(SymmetricBrush.COSINE_CIRCLE.clone());
            brush.setRadius(6);
            brush.setLevel(0.5f); // at the brush's centre 2 blocks per tick, 1 in Mountain
            setActive(true);
            brush.hover(new Point(60, 60));
        });
    }

    @AfterEach
    void tearDown() throws Exception {
        SwingUtilities.invokeAndWait(() -> setActive(false));
    }

    private void setActive(boolean active) {
        try {
            brush.setActive(active);
        } catch (Exception exception) {
            throw new AssertionError(exception);
        }
    }

    private void mode(HeightBrush.Mode mode) throws Exception {
        SwingUtilities.invokeAndWait(() -> brush.setMode(mode));
    }

    private void stroke(int x, int y, boolean rightClick, int ticks) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (int tick = 0; tick < ticks; tick++)
                brush.tick(x, y, rightClick, tick == 0, 1f);
            brush.finished();
        });
    }

    /** WorldPainter's brush filter with only its heights set. */
    private DefaultFilter heightFilter(int above, int below) {
        return new DefaultFilter(dimension, false, false, above, below, false, false, null, false, null, -1, false);
    }

    /** Hills with heights between whole blocks, across the water level. */
    private void hills() {
        for (int x = 0; x < SIZE; x++)
            for (int y = 0; y < SIZE; y++)
                dimension.setHeightAt(x, y, (float) (63.37 + 9 * Math.sin(x / 7.0) * Math.cos(y / 5.0)));
    }

    private int[] heights() {
        var heights = new int[SIZE * SIZE];
        Arrays.setAll(heights, i -> dimension.getRawHeightAt(i % SIZE, i / SIZE));
        return heights;
    }

    private int[] waterLevels() {
        var levels = new int[SIZE * SIZE];
        Arrays.setAll(levels, i -> dimension.getWaterLevelAt(i % SIZE, i / SIZE));
        return levels;
    }

    // ---- Raise/Lower ----

    /** Weak and strong brushes, in the middle, on the edge and off the map. */
    @ParameterizedTest
    @CsvSource({"0.01,60,60,false", "0.03,60,60,true", "0.1,60,60,false", "0.37,60,60,true", "0.5,1,60,true",
            "0.37,-4,60,true", "0.5,60,60,false"})
    void raisingAndThenLoweringForFiveSecondsRestoresTheTerrain(float intensity, int x, int y, boolean transformWater)
            throws Exception {
        hills();
        int[] heights = heights(), water = waterLevels();
        SwingUtilities.invokeAndWait(() -> {
            brush.setRadius(15);
            brush.setLevel(intensity);
            brush.setTransformWater(transformWater);
        });
        stroke(x, y, false, FIVE_SECONDS);
        assertFalse(Arrays.equals(heights, heights()), "the first stroke raises the terrain");
        stroke(x, y, true, FIVE_SECONDS);
        assertArrayEquals(heights, heights(), "terrain");
        assertArrayEquals(water, waterLevels(), "water");
        // and the other way round
        stroke(x, y, true, FIVE_SECONDS);
        stroke(x, y, false, FIVE_SECONDS);
        assertArrayEquals(heights, heights(), "terrain, lowered first");
        assertArrayEquals(water, waterLevels(), "water, lowered first");
    }

    @Test
    void raisingKeepsTheBumps() throws Exception {
        dimension.setHeightAt(61, 60, 73.5f);
        SwingUtilities.invokeAndWait(() -> brush.setBrush(SymmetricBrush.CONSTANT_SQUARE.clone()));
        stroke(60, 60, false, 5);
        assertEquals(80f, dimension.getHeightAt(60, 60), "2 blocks per tick, twice WorldPainter's Height tool");
        assertEquals(83.5f, dimension.getHeightAt(61, 60), "raised from its own height");
    }

    @Test
    void theFiltersHeightsLimitRaisingAndLowering() throws Exception {
        SwingUtilities.invokeAndWait(() -> brush.setFilter(heightFilter(68, 73)));
        stroke(60, 60, false, 20);
        assertEquals(73f, dimension.getHeightAt(60, 60), 0.01f);
        stroke(60, 60, true, 20);
        assertEquals(68f, dimension.getHeightAt(60, 60), 0.01f);
    }

    @Test
    void terrainStopsAtTheEndsOfTheWorld() throws Exception {
        SwingUtilities.invokeAndWait(() -> brush.setLevel(1f));
        stroke(60, 60, false, 100);
        assertEquals(319f, dimension.getHeightAt(60, 60));
        stroke(60, 60, true, 200);
        assertEquals(MIN, dimension.getHeightAt(60, 60));
    }

    // ---- water ----

    @Test
    void theWaterSurfaceStaysUnlessWaterIsTransformed() throws Exception {
        dimension.setWaterLevelAt(60, 60, 75);
        stroke(60, 60, false, 1);
        assertEquals(75, dimension.getWaterLevelAt(60, 60), "three deep now");
        stroke(60, 60, true, 6); // to 60, below the stored level of 62 around the lake
        assertTrue(Positions.isWet(dimension, 61, 60), "land lowered below its water level floods");
    }

    @Test
    void transformWaterKeepsTheDepthAndDryLandDry() throws Exception {
        dimension.setWaterLevelAt(60, 60, 75);
        dimension.setBitLayerValueAt(FloodWithLava.INSTANCE, 60, 60, true);
        SwingUtilities.invokeAndWait(() -> brush.setTransformWater(true));
        stroke(60, 60, true, 6);
        assertEquals(58f, dimension.getHeightAt(60, 60));
        assertEquals(63, dimension.getWaterLevelAt(60, 60), "still five deep");
        assertTrue(dimension.getBitLayerValueAt(FloodWithLava.INSTANCE, 60, 60), "lava moves along as lava");
        assertFalse(Positions.isWet(dimension, 61, 60), "dry land stays dry below the water level");
    }

    @Test
    void transformWaterIsOnlyForRaiseLower() throws Exception {
        dimension.setWaterLevelAt(60, 60, 75);
        SwingUtilities.invokeAndWait(() -> brush.setTransformWater(true));
        assertTrue(hasSetting("HeightBrush.TransformWater"));
        mode(HeightBrush.Mode.MOUNTAIN);
        assertFalse(hasSetting("HeightBrush.TransformWater"));
        assertTrue(hasSetting("HeightBrush.ApplyTheme"));
        stroke(60, 60, false, 3);
        assertEquals(75, dimension.getWaterLevelAt(60, 60));
    }

    private boolean hasSetting(String name) {
        for (Component item : brush.settingsMenu().getComponents())
            if (name.equals(item.getName()))
                return true;
        return false;
    }

    // ---- Flatten ----

    @Test
    void autoFlattensToTheExactHeightWhereTheStrokeStarts() throws Exception {
        dimension.setHeightAt(60, 60, 73.25f);
        mode(HeightBrush.Mode.FLATTEN);
        stroke(60, 60, true, 5);
        assertEquals(TERRAIN, dimension.getHeightAt(61, 60), "right click does nothing");
        SwingUtilities.invokeAndWait(() -> brush.setLevel(0.02f)); // weak strokes reach the target too
        stroke(60, 60, false, 2000);
        assertEquals(73.25f, dimension.getHeightAt(61, 60));
        assertEquals(73.25f, brush.target());
    }

    @Test
    void aFlattenStrokeFromOffTheMapPullsToTheOceanFloor() throws Exception {
        mode(HeightBrush.Mode.FLATTEN);
        SwingUtilities.invokeAndWait(() -> {
            brush.setLevel(1f);
            brush.setBrush(SymmetricBrush.CONSTANT_SQUARE.clone());
            brush.tick(-3, 60, false, true, 1f);
        });
        assertEquals(42f, dimension.getHeightAt(3, 60));
        assertEquals(TERRAIN, dimension.getHeightAt(4, 60), "beyond the brush");
        SwingUtilities.invokeAndWait(() -> brush.tick(20, 60, false, false, 1f));
        assertEquals(42f, dimension.getHeightAt(20, 60), "dragged onto the map the stroke keeps its target");
    }

    /**
     * As WorldPainter's timer runs a press with Ctrl held, in both Flatten modes.
     */
    @ParameterizedTest
    @EnumSource(value = HeightBrush.Mode.class, names = {"FLATTEN", "FLATTEN_UP_DOWN"})
    void ctrlClickPicksTheTargetForTheNextStrokes(HeightBrush.Mode mode) throws Exception {
        dimension.setHeightAt(20, 20, 84.25f);
        mode(mode);
        var ctrlDown = MouseOrTabletOperation.class.getDeclaredField("ctrlDown");
        ctrlDown.setAccessible(true);
        ctrlDown.set(brush, true);
        stroke(20, 20, false, 5);
        ctrlDown.set(brush, false);
        assertEquals(84.25f, brush.target());
        assertFalse(brush.autoTarget(), "the next stroke keeps it");
        assertEquals(TERRAIN, dimension.getHeightAt(21, 20), "picking paints nothing");
        SwingUtilities.invokeAndWait(() -> brush.setLevel(1f));
        stroke(60, 60, false, 5);
        assertEquals(84.25f, dimension.getHeightAt(60, 60), 0.01f);
    }

    @Test
    void openingAPanelKeepsTheTargetBeingTyped() throws Exception {
        mode(HeightBrush.Mode.FLATTEN);
        type('8', '5');
        SwingUtilities.invokeAndWait(() -> {
            for (Component item : brush.settingsMenu().getComponents())
                if ("HeightBrush.TrimBrushes".equals(item.getName()))
                    ((AbstractButton) item).doClick(0);
        });
        assertEquals(85f, brush.target());
        assertNull(brush.header(), "no longer typing");
        assertEquals(List.of("Enter: run · Esc: cancel"), brush.explanation());
    }

    @Test
    void aTypedTargetWithDecimalsAlsoHoldsOffTheMap() throws Exception {
        mode(HeightBrush.Mode.FLATTEN);
        type('6', '5', '.', '5', '\n');
        assertEquals(65.5f, brush.target());
        assertFalse(brush.autoTarget());
        SwingUtilities.invokeAndWait(() -> {
            brush.setLevel(1f);
            brush.setBrush(SymmetricBrush.CONSTANT_SQUARE.clone());
        });
        stroke(-3, 60, false, 1);
        assertEquals(65.5f, dimension.getHeightAt(0, 60));
    }

    @Test
    void flattenUpDownMovesOneWayPerButton() throws Exception {
        dimension.setHeightAt(60, 60, 80);
        dimension.setHeightAt(61, 60, 60);
        mode(HeightBrush.Mode.FLATTEN_UP_DOWN);
        SwingUtilities.invokeAndWait(() -> brush.pick(70, "terrain"));
        stroke(60, 60, false, 1);
        assertEquals(80f, dimension.getHeightAt(60, 60));
        assertTrue(dimension.getHeightAt(61, 60) > 60);
        float raised = dimension.getHeightAt(61, 60);
        stroke(60, 60, true, 1);
        assertTrue(dimension.getHeightAt(60, 60) < 80);
        assertEquals(raised, dimension.getHeightAt(61, 60));
    }

    // ---- Smooth ----

    @Test
    void smoothPullsASpikeTowardTheAverageAroundIt() throws Exception {
        dimension.setHeightAt(60, 60, TERRAIN + 121); // adds one block to the average of 11 x 11
        mode(HeightBrush.Mode.SMOOTH);
        SwingUtilities.invokeAndWait(() -> brush.setLevel(1f));
        stroke(60, 60, true, 3);
        assertEquals(TERRAIN + 121f, dimension.getHeightAt(60, 60), "right click does nothing");
        stroke(60, 60, false, 1);
        assertEquals(TERRAIN + 1f, dimension.getHeightAt(60, 60), 1 / 256f);
    }

    @Test
    void smoothLeavesFlatTerrainAtTheMapsEdge() throws Exception {
        mode(HeightBrush.Mode.SMOOTH);
        int[] heights = heights();
        stroke(-2, 1, false, 10);
        assertArrayEquals(heights, heights(), "what is off the map does not count");
    }

    // ---- Mountain ----

    @Test
    void mountainGrowsAPeakAndSparesWhatTheFilterExcludes() throws Exception {
        mode(HeightBrush.Mode.MOUNTAIN);
        for (int x = 61; x < SIZE; x++)
            dimension.setHeightAt(x, 60, 60);
        SwingUtilities.invokeAndWait(() -> {
            brush.setRadius(30);
            brush.setFilter(heightFilter(65, Integer.MIN_VALUE));
        });
        stroke(60, 60, false, 10);
        assertEquals(80f, dimension.getHeightAt(60, 60));
        assertTrue(dimension.getHeightAt(58, 60) > TERRAIN);
        assertEquals(60f, dimension.getHeightAt(61, 60), "filtered out");
    }

    /** On hills, weak and strong, holding the second button longer too. */
    @ParameterizedTest
    @CsvSource({"0.1,40,0", "0.3,40,0", "0.5,40,0", "0.5,15,0", "0.5,40,7", "0.8,60,0", "0.3,60,20"})
    void theOtherButtonTakesAMountainOrHoleBackToTheGround(float intensity, int radius, int longer) throws Exception {
        hills();
        int[] heights = heights();
        mode(HeightBrush.Mode.MOUNTAIN);
        SwingUtilities.invokeAndWait(() -> {
            brush.setRadius(radius);
            brush.setLevel(intensity);
        });
        for (boolean rightClickFirst : new boolean[]{false, true}) {
            stroke(60, 60, rightClickFirst, FIVE_SECONDS);
            assertFalse(Arrays.equals(heights, heights()));
            stroke(60, 60, !rightClickFirst, FIVE_SECONDS + longer);
            assertArrayEquals(heights, heights(), rightClickFirst ? "dug, then raised" : "raised, then dug");
        }
    }

    @Test
    void aMountainRaisedInSeveralStrokesGoesBackInOne() throws Exception {
        hills();
        int[] heights = heights();
        mode(HeightBrush.Mode.MOUNTAIN);
        SwingUtilities.invokeAndWait(() -> brush.setRadius(40));
        stroke(60, 60, false, 20);
        stroke(60, 60, true, 5);
        stroke(60, 60, false, 15);
        stroke(60, 60, true, 30);
        assertArrayEquals(heights, heights());
        stroke(60, 60, true, 5);
        assertTrue(dimension.getRawHeightAt(60, 60) < heights[60 * SIZE + 60], "the next right click digs a hole");
    }

    @Test
    void terrainChangedSinceTheMountainStaysAsItIs() throws Exception {
        mode(HeightBrush.Mode.MOUNTAIN);
        SwingUtilities.invokeAndWait(() -> brush.setRadius(40));
        stroke(60, 60, false, 20);
        dimension.setHeightAt(61, 60, 200); // another tool
        stroke(60, 60, true, 30);
        assertEquals(TERRAIN, dimension.getHeightAt(60, 60));
        assertEquals(200f, dimension.getHeightAt(61, 60));
    }

    @Test
    void aMountainRisesAsAWholeFromWhereTheStrokeStarts() throws Exception {
        mode(HeightBrush.Mode.MOUNTAIN);
        SwingUtilities.invokeAndWait(() -> brush.setRadius(40));
        stroke(60, 60, false, 10);
        assertEquals(TERRAIN + 10, dimension.getHeightAt(60, 60));
        // half way out the round brush has half its strength (give or take the noise)
        assertEquals(TERRAIN + 5, dimension.getHeightAt(80, 60), 0.6f);
        assertTrue(dimension.getHeightAt(90, 60) > TERRAIN + 1, "its foot too");
        stroke(60, 60, false, 10);
        assertEquals(TERRAIN + 20, dimension.getHeightAt(60, 60));
        assertEquals(TERRAIN + 10, dimension.getHeightAt(80, 60), 1.2f, "a second stroke grows the same mountain");
    }

    @Test
    void aMountainOnASlopeLeavesNoEdgeAroundTheBrush() throws Exception {
        for (int x = 0; x < SIZE; x++)
            for (int y = 0; y < SIZE; y++)
                dimension.setHeightAt(x, y, x); // rises by one block per block
        mode(HeightBrush.Mode.MOUNTAIN);
        SwingUtilities.invokeAndWait(() -> brush.setRadius(30));
        stroke(60, 60, false, 10);
        assertEquals(70f, dimension.getHeightAt(60, 60));
        assertEquals(31f, dimension.getHeightAt(31, 60), 0.3f, "the low rim is still the slope");
        assertEquals(89f, dimension.getHeightAt(89, 60), "and so is the high one");
    }

    @Test
    void mountainOffTheMapOnlyDigs() throws Exception {
        mode(HeightBrush.Mode.MOUNTAIN);
        int[] heights = heights();
        stroke(-1, 60, false, 5);
        assertArrayEquals(heights, heights(), "raising needs terrain under the peak");
        stroke(-1, 60, true, 1);
        assertTrue(dimension.getHeightAt(0, 60) < 0, "as WorldPainter's Raise Mountain");
    }

    // ---- HUD ----

    @Test
    void tabCyclesTheModes() throws Exception {
        for (var mode : new HeightBrush.Mode[]{HeightBrush.Mode.FLATTEN, HeightBrush.Mode.FLATTEN_UP_DOWN,
                HeightBrush.Mode.SMOOTH, HeightBrush.Mode.MOUNTAIN, HeightBrush.Mode.PLACE_MOUNTAIN,
                HeightBrush.Mode.RAISE_LOWER}) {
            type('\t');
            assertEquals(mode, brush.mode());
        }
    }

    @Test
    void theReadoutShowsTheChangeOnlyDuringTheStroke() throws Exception {
        dimension.setHeightAt(60, 60, 72.3f);
        dimension.setWaterLevelAt(60, 60, 80);
        SwingUtilities.invokeAndWait(() -> {
            for (int tick = 0; tick < 3; tick++)
                brush.tick(60, 60, true, tick == 0, 1f);
        });
        String during = brush.readout(dimension, 60, 60);
        assertTrue(during.startsWith("Terrain 66.3   Max -6.0   Slope "), during);
        assertTrue(during.endsWith("Depth 14"), during);
        SwingUtilities.invokeAndWait(brush::finished);
        assertFalse(brush.readout(dimension, 60, 60).contains("Max"));
        assertEquals("Terrain 70.0", brush.readout(dimension, 0, 0), "no slope at the map's edge, no depth on land");
    }

    @Test
    void theReadoutShowsTheStrokesLargestChangeAnywhere() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (int tick = 0; tick < 5; tick++)
                brush.tick(60, 60, false, tick == 0, 1f);
            brush.tick(90, 60, false, false, 1f); // the drag goes on
        });
        assertEquals("Terrain 72.0   Max +10.0", brush.readout(dimension, 90, 60).split("   Slope")[0]);
        assertEquals("Terrain 70.0   Max +10.0", brush.readout(dimension, 0, 0), "also where the stroke never was");
        SwingUtilities.invokeAndWait(brush::finished);
        stroke(30, 30, true, 1);
        SwingUtilities.invokeAndWait(() -> brush.tick(30, 30, true, true, 1f));
        assertTrue(brush.readout(dimension, 0, 0).endsWith("Max -2.0"), "the next stroke starts at 0");
        SwingUtilities.invokeAndWait(brush::finished);
    }

    @Test
    void aStrokeThatRaisesAndLowersShowsBoth() throws Exception {
        for (int y = 0; y < SIZE; y++)
            for (int x = 0; x < SIZE; x++)
                dimension.setHeightAt(x, y, x < 60 ? 67f : 72f);
        mode(HeightBrush.Mode.FLATTEN);
        SwingUtilities.invokeAndWait(() -> {
            brush.setBrush(SymmetricBrush.CONSTANT_SQUARE.clone());
            brush.setRadius(6);
            brush.setLevel(1f);
            brush.setAutoTarget(false);
            brush.setTarget(70);
            brush.tick(60, 60, false, true, 1f);
        });
        assertTrue(brush.readout(dimension, 0, 0).endsWith("Max +3.0 / -2.0"), brush.readout(dimension, 0, 0));
        SwingUtilities.invokeAndWait(brush::finished);
    }

    @Test
    void applyThemePaintsTheNewHeight() throws Exception {
        dimension.setTerrainAt(60, 60, Terrain.OBSIDIAN);
        stroke(60, 60, false, 1);
        assertEquals(Terrain.OBSIDIAN, dimension.getTerrainAt(60, 60), "off at first");
        SwingUtilities.invokeAndWait(() -> brush.setApplyTheme(true));
        stroke(60, 60, false, 1);
        assertNotEquals(Terrain.OBSIDIAN, dimension.getTerrainAt(60, 60));
    }

    private void type(char... keys) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (char key : keys) {
                int code = key == '.' ? KeyEvent.VK_PERIOD : key;
                brush.dispatchKeyEvent(new KeyEvent(view, KeyEvent.KEY_PRESSED, 0, 0, code, key));
                brush.dispatchKeyEvent(new KeyEvent(view, KeyEvent.KEY_TYPED, 0, 0, KeyEvent.VK_UNDEFINED, key));
            }
        });
    }

    // ---- Place mountain ----

    private void mouse(int id, double viewX, double viewY) throws Exception {
        SwingUtilities.invokeAndWait(() -> view.dispatchEvent(new MouseEvent(view, id, System.currentTimeMillis(),
                id == MouseEvent.MOUSE_RELEASED ? 0 : InputEvent.BUTTON1_DOWN_MASK, (int) Math.round(viewX),
                (int) Math.round(viewY), 1, false, MouseEvent.BUTTON1)));
    }

    private void drag(double fromX, double fromY, double toX, double toY) throws Exception {
        mouse(MouseEvent.MOUSE_PRESSED, fromX, fromY);
        mouse(MouseEvent.MOUSE_DRAGGED, (fromX + toX) / 2, (fromY + toY) / 2);
        mouse(MouseEvent.MOUSE_DRAGGED, toX, toY);
        mouse(MouseEvent.MOUSE_RELEASED, toX, toY);
    }

    private void click(double viewX, double viewY) throws Exception {
        mouse(MouseEvent.MOUSE_PRESSED, viewX, viewY);
        mouse(MouseEvent.MOUSE_RELEASED, viewX, viewY);
    }

    /**
     * At 60, 60 with radius 20; one pixel per block. Returns that point in the
     * view.
     */
    private Point placeMountain() throws Exception {
        mode(HeightBrush.Mode.PLACE_MOUNTAIN);
        SwingUtilities.invokeAndWait(() -> {
            view.setSize(900, 700);
            view.moveTo(new Point(60, 60));
            brush.setRadius(20);
        });
        SwingUtilities.invokeAndWait(() -> {
        }); // the view settles on its new size
        Point at = view.worldToView(60, 60);
        click(at.x, at.y);
        assertTrue(brush.placed().isPlaced());
        return at;
    }

    private void press(int key) throws Exception {
        SwingUtilities.invokeAndWait(() -> assertTrue(
                brush.dispatchKeyEvent(new KeyEvent(view, KeyEvent.KEY_PRESSED, 0, 0, key, KeyEvent.CHAR_UNDEFINED))));
    }

    /** The terrain follows a little later, by a timer. */
    private void settle() throws Exception {
        Thread.sleep(400);
        SwingUtilities.invokeAndWait(() -> {
        });
    }

    @Test
    void theTerrainFollowsAPlacedMountainUntilItIsApplied() throws Exception {
        Point at = placeMountain();
        settle();
        assertEquals(TERRAIN + 50f, dimension.getHeightAt(60, 60), 0.5f, "shown at once");
        assertEquals(TERRAIN + 25f, dimension.getHeightAt(70, 60), 3f, "half way down");
        assertEquals(TERRAIN, dimension.getHeightAt(82, 60), "beyond its radius");
        click(at.x + 200, at.y + 150);
        drag(at.x, at.y, at.x + 45, at.y);
        SwingUtilities.invokeAndWait(() -> brush.setStrength(80));
        settle();
        assertEquals(TERRAIN, dimension.getHeightAt(60, 60), "no longer where it was");
        assertEquals(TERRAIN + 80f, dimension.getHeightAt(105, 60), 0.5f);
        press(KeyEvent.VK_ENTER);
        assertEquals(TERRAIN + 80f, dimension.getHeightAt(105, 60), 0.5f);
        assertFalse(brush.placed().isPlaced(), "ready for the next one");
    }

    /**
     * However long and often it was changed; what was painted before is the next
     * step.
     */
    @Test
    void aPlacedMountainIsOneUndoStep() throws Exception {
        var undo = new UndoManager(100);
        dimension.registerUndoManager(undo);
        dimension.armSavePoint();
        int[] untouched = heights();
        stroke(30, 30, false, 5);
        dimension.armSavePoint(); // as WorldPainter after a stroke
        int[] painted = heights();
        Point at = placeMountain();
        for (int step = 1; step <= 3; step++) {
            settle();
            drag(at.x + (step - 1) * 10, at.y, at.x + step * 10, at.y);
        }
        SwingUtilities.invokeAndWait(() -> brush.setAddsToTerrain(true));
        press(KeyEvent.VK_ENTER);
        assertFalse(Arrays.equals(painted, heights()));
        assertTrue(undo.undo());
        assertArrayEquals(painted, heights(), "one undo takes all of the mountain back");
        assertTrue(undo.undo());
        assertArrayEquals(untouched, heights());
    }

    @Test
    void leavingAPlacedMountainAloneRestoresTheTerrain() throws Exception {
        hills();
        int[] ground = heights();
        Point at = placeMountain();
        settle();
        assertFalse(Arrays.equals(ground, heights()));
        SwingUtilities.invokeAndWait(brush::interrupt); // WorldPainter is about to save
        assertArrayEquals(ground, heights(), "it is not saved");
        mouse(MouseEvent.MOUSE_MOVED, at.x + 100, at.y);
        settle();
        assertFalse(Arrays.equals(ground, heights()), "and comes back with the mouse");
        var menu = new JMenu("File");
        new JMenuBar().add(menu);
        SwingUtilities.invokeAndWait(() -> menu.dispatchEvent(
                new MouseEvent(menu, MouseEvent.MOUSE_PRESSED, 0, 0, 1, 1, 1, false, MouseEvent.BUTTON1)));
        assertArrayEquals(ground, heights(), "WorldPainter's menus");
        mouse(MouseEvent.MOUSE_MOVED, at.x + 100, at.y);
        settle();
        assertArrayEquals(ground, heights(), "on the way to Save in the open menu");
        SwingUtilities.invokeAndWait(() -> MenuSelectionManager.defaultManager().clearSelectedPath());
        mouse(MouseEvent.MOUSE_MOVED, at.x + 100, at.y);
        settle();
        assertFalse(Arrays.equals(ground, heights()));
        SwingUtilities.invokeAndWait(() -> assertFalse(brush.dispatchKeyEvent(
                new KeyEvent(view, KeyEvent.KEY_PRESSED, 0, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_S, 's'))));
        assertArrayEquals(ground, heights(), "Ctrl + S goes on to WorldPainter, without the mountain");
        mouse(MouseEvent.MOUSE_MOVED, at.x + 100, at.y);
        settle();
        assertFalse(Arrays.equals(ground, heights()));
        mode(HeightBrush.Mode.SMOOTH);
        assertArrayEquals(ground, heights(), "another mode");
        mode(HeightBrush.Mode.PLACE_MOUNTAIN);
        settle();
        assertFalse(Arrays.equals(ground, heights()));
        SwingUtilities.invokeAndWait(() -> setActive(false));
        assertArrayEquals(ground, heights(), "another tool");
        SwingUtilities.invokeAndWait(() -> setActive(true));
        settle();
        SwingUtilities.invokeAndWait(() -> assertTrue(brush.dispatchKeyEvent(
                new KeyEvent(view, KeyEvent.KEY_PRESSED, 0, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_Z, 'z'))));
        assertArrayEquals(ground, heights(), "Ctrl + Z");
        assertFalse(brush.placed().isPlaced());
    }

    private void raiseEverythingBy(float blocks) {
        for (int y = 0; y < SIZE; y++)
            for (int x = 0; x < SIZE; x++)
                dimension.setHeightAt(x, y, dimension.getHeightAt(x, y) + blocks);
    }

    /** As the applicator runs a macro, on the EDT or a thread of its own. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aMacroDoesNotSeeAPlacedMountain(boolean onEdt) throws Exception {
        Point at = placeMountain();
        settle();
        Runnable macro = () -> BrushTool.withoutPlaced(() -> {
            try {
                if (!onEdt) {
                    mouse(MouseEvent.MOUSE_MOVED, at.x + 100, at.y); // must not bring it back yet
                    settle();
                }
            } catch (Exception exception) {
                throw new AssertionError(exception);
            }
            assertEquals(TERRAIN, dimension.getHeightAt(60, 60));
            raiseEverythingBy(10);
            return null;
        });
        if (onEdt)
            SwingUtilities.invokeAndWait(macro);
        else
            macro.run();
        mouse(MouseEvent.MOUSE_MOVED, at.x + 100, at.y);
        settle();
        assertEquals(TERRAIN + 60f, dimension.getHeightAt(60, 60), 0.5f, "back, on the new ground");
        press(KeyEvent.VK_ESCAPE);
        assertEquals(TERRAIN + 10f, dimension.getHeightAt(60, 60));
        assertEquals(TERRAIN + 10f, dimension.getHeightAt(5, 5));
    }

    /** Something changed part of the terrain without telling the tool. */
    @Test
    void escKeepsWhatElseChangedBelowAPlacedMountain() throws Exception {
        placeMountain();
        settle();
        dimension.setHeightAt(60, 60, 90f);
        press(KeyEvent.VK_ESCAPE);
        assertEquals(90f, dimension.getHeightAt(60, 60), "the other change");
        assertEquals(TERRAIN, dimension.getHeightAt(61, 60), "the mountain is gone beside it");
    }

    @Test
    void closingWorldPainterOrPressingOutsideTheMapTakesAPlacedMountainOff() throws Exception {
        int[] ground = heights();
        Point at = placeMountain();
        settle();
        var layerPalette = new JPanel();
        SwingUtilities.invokeAndWait(() -> layerPalette.dispatchEvent(
                new MouseEvent(layerPalette, MouseEvent.MOUSE_PRESSED, 0, 0, 1, 1, 1, false, MouseEvent.BUTTON1)));
        assertArrayEquals(ground, heights(), "a palette");
        mouse(MouseEvent.MOUSE_MOVED, at.x + 100, at.y);
        settle();
        assertFalse(Arrays.equals(ground, heights()));
        var ownMenu = new JPopupMenu();
        ownMenu.setInvoker(view);
        SwingUtilities.invokeAndWait(() -> ownMenu.dispatchEvent(
                new MouseEvent(ownMenu, MouseEvent.MOUSE_PRESSED, 0, 0, 1, 1, 1, false, MouseEvent.BUTTON1)));
        assertFalse(Arrays.equals(ground, heights()), "the tool's own menus leave it");
        assumeFalse(GraphicsEnvironment.isHeadless());
        SwingUtilities.invokeAndWait(() -> {
            var window = new JFrame();
            window.dispatchEvent(new WindowEvent(window, WindowEvent.WINDOW_CLOSING));
            window.dispose();
        });
        assertArrayEquals(ground, heights(), "the window's X");
    }

    @Test
    void aPlacedMountainStaysInItsDimension() throws Exception {
        Point at = placeMountain();
        settle();
        Dimension surface = dimension;
        Dimension nether = TestDimension.createDimension(new TestDimension.DimensionParams(
                new Rectangle(0, 0, SIZE, SIZE), MIN, 320, 90, 1, WATER, DefaultPlugin.JAVA_ANVIL_1_19, Terrain.GRASS));
        SwingUtilities.invokeAndWait(() -> {
            brush.interrupt();
            view.setDimension(nether);
            view.moveTo(new Point(60, 60));
        });
        mouse(MouseEvent.MOUSE_MOVED, at.x, at.y);
        settle();
        assertEquals(TERRAIN, surface.getHeightAt(60, 60));
        assertEquals(90f, nether.getHeightAt(60, 60));
        SwingUtilities.invokeAndWait(() -> {
            setActive(false);
            setActive(true);
        });
        settle();
        assertEquals(90f, nether.getHeightAt(60, 60), "nor when the tool is chosen again");
        SwingUtilities.invokeAndWait(() -> view.setDimension(surface));
        mouse(MouseEvent.MOUSE_MOVED, at.x, at.y);
        SwingUtilities.invokeAndWait(() -> brush.setStrength(30));
        settle();
        assertEquals(TERRAIN + 30f, surface.getHeightAt(60, 60), 0.5f, "still there");
        assertEquals(90f, nether.getHeightAt(60, 60));
    }

    // ---- WorldPainter's own handling of the mouse buttons ----

    /**
     * WorldPainter then takes the buttons from Swing's events, as on Linux with
     * Wayland, instead of from the tablet library, which tests cannot drive.
     */
    private void withoutTabletSupport() throws Exception {
        String property = "org.pepsoft.worldpainter.disableTabletSupport";
        SwingUtilities.invokeAndWait(() -> setActive(false));
        System.setProperty(property, "true");
        try {
            brush = new HeightBrush();
        } finally {
            System.clearProperty(property);
        }
        SwingUtilities.invokeAndWait(() -> {
            brush.setView(view);
            brush.setBrush(SymmetricBrush.COSINE_CIRCLE.clone());
            brush.setRadius(6);
            brush.setLevel(0.5f);
            view.setSize(900, 700);
            view.moveTo(new Point(60, 60));
            setActive(true);
            brush.hover(new Point(60, 60));
        });
        SwingUtilities.invokeAndWait(() -> {
        });
    }

    @Test
    void aPlacedMountainCanBeDraggedWithoutTabletSupport() throws Exception {
        withoutTabletSupport();
        var undo = new UndoManager(100);
        dimension.registerUndoManager(undo);
        dimension.armSavePoint();
        int[] ground = heights();
        Point at = placeMountain();
        settle();
        drag(at.x, at.y, at.x + 30, at.y);
        settle();
        assertEquals(TERRAIN + 50f, dimension.getHeightAt(90, 60), 0.5f);
        press(KeyEvent.VK_ENTER);
        assertTrue(undo.undo());
        assertArrayEquals(ground, heights(), "one undo step");
    }

    /** The release belongs to another mode than the press. */
    @ParameterizedTest
    @EnumSource(value = HeightBrush.Mode.class, names = {"RAISE_LOWER", "MOUNTAIN"})
    void changingTheModeEndsARunningStroke(HeightBrush.Mode first) throws Exception {
        withoutTabletSupport();
        mode(first);
        Point at = view.worldToView(60, 60);
        mouse(MouseEvent.MOUSE_PRESSED, at.x, at.y);
        settle();
        assertTrue(dimension.getHeightAt(60, 60) > TERRAIN, "the stroke runs");
        assertTrue(App.getInstance().isAutosavePaused());
        mode(HeightBrush.Mode.PLACE_MOUNTAIN);
        assertFalse(App.getInstance().isAutosavePaused());
        mouse(MouseEvent.MOUSE_RELEASED, at.x, at.y);
        mode(HeightBrush.Mode.RAISE_LOWER);
        int[] after = heights();
        settle();
        assertArrayEquals(after, heights(), "nothing paints without a button");
    }

    @Test
    void changingTheModeEndsADragOfAPlacedMountain() throws Exception {
        Point at = placeMountain();
        mouse(MouseEvent.MOUSE_PRESSED, at.x, at.y);
        mouse(MouseEvent.MOUSE_DRAGGED, at.x + 10, at.y);
        press(KeyEvent.VK_TAB);
        mouse(MouseEvent.MOUSE_RELEASED, at.x + 10, at.y);
        mode(HeightBrush.Mode.PLACE_MOUNTAIN);
        mouse(MouseEvent.MOUSE_MOVED, at.x + 40, at.y);
        settle();
        assertEquals(TERRAIN + 50f, dimension.getHeightAt(60, 60), 0.5f, "where it was");
        assertEquals(TERRAIN, dimension.getHeightAt(100, 60));
    }

    /**
     * A cone whose image can change: its tip moves from the right to the centre.
     */
    private static final class ConeBrush extends AbstractBrush
    {
        private final int[] tip;
        private int radius;

        ConeBrush(int[] tip) {
            super("Cone");
            this.tip = tip; // shared with the copies tools make, as an image file
        }

        @Override
        public float getStrength(int x, int y) {
            return getFullStrength(x, y) * getLevel();
        }

        @Override
        public float getFullStrength(int x, int y) {
            return (float) Math.max(0, 1 - Math.hypot(x - tip[0] * radius / 2.0, y) / (radius / 2.0));
        }

        @Override
        public int getRadius() {
            return radius;
        }

        @Override
        public void setRadius(int radius) {
            this.radius = radius;
        }

        @Override
        public float getLevel() {
            return 0.5f;
        }

        @Override
        public void setLevel(float level) {
        }

        @Override
        public BrushShape getBrushShape() {
            return BrushShape.BITMAP;
        }
    }

    /** As Trim brushes changes them. */
    @Test
    void newBrushImagesAreUsedAtOnce() throws Exception {
        int[] tip = {1};
        SwingUtilities.invokeAndWait(() -> brush.setBrush(new ConeBrush(tip)));
        placeMountain();
        settle();
        assertEquals(TERRAIN + 50f, dimension.getHeightAt(70, 60), 2f);
        tip[0] = 0;
        SwingUtilities.invokeAndWait(() -> brush.brushImagesReloaded());
        settle();
        assertEquals(TERRAIN + 50f, dimension.getHeightAt(60, 60), 2f, "the placed mountain");
        assertEquals(TERRAIN, dimension.getHeightAt(72, 60));
        press(KeyEvent.VK_ESCAPE);

        tip[0] = 1;
        mode(HeightBrush.Mode.MOUNTAIN);
        SwingUtilities.invokeAndWait(() -> brush.brushImagesReloaded());
        stroke(30, 30, false, 3);
        assertTrue(dimension.getHeightAt(40, 30) > TERRAIN + 2);
        tip[0] = 0;
        SwingUtilities.invokeAndWait(() -> brush.brushImagesReloaded());
        stroke(30, 90, false, 3);
        assertEquals(TERRAIN + 3f, dimension.getHeightAt(30, 90), 0.1f, "Mountain, with its tip under the mouse");
    }

    /** The filter looks at the ground, not at the mountain on it. */
    @Test
    void theBrushFilterKeepsWorkingWhileAPlacedMountainChanges() throws Exception {
        SwingUtilities.invokeAndWait(() -> brush.setFilter(heightFilter(Integer.MIN_VALUE, 75)));
        placeMountain();
        for (int strength : new int[]{40, 60, 50}) {
            SwingUtilities.invokeAndWait(() -> brush.setStrength(strength));
            settle();
            assertEquals(TERRAIN + strength, dimension.getHeightAt(60, 60), 0.5f);
        }
    }

    /** WorldPainter's Undo button reverts the terrain behind the tool's back. */
    @Test
    void afterAnUndoThePlacedMountainStartsFromTheTerrainAsItIs() throws Exception {
        placeMountain();
        settle();
        for (int y = 0; y < SIZE; y++)
            for (int x = 0; x < SIZE; x++)
                dimension.setHeightAt(x, y, 80f);
        SwingUtilities.invokeAndWait(() -> brush.setStrength(20));
        settle();
        assertEquals(100f, dimension.getHeightAt(60, 60), 0.5f);
        press(KeyEvent.VK_ESCAPE);
        assertEquals(80f, dimension.getHeightAt(60, 60));
    }

    @Test
    void escRemovesAPlacedMountain() throws Exception {
        int[] flat = heights();
        placeMountain();
        settle();
        press(KeyEvent.VK_ESCAPE);
        assertFalse(brush.placed().isPlaced());
        assertArrayEquals(flat, heights());
    }

    @Test
    void draggingMovesAndTheHandlesScaleAPlacedMountain() throws Exception {
        Point at = placeMountain();
        drag(at.x + 5, at.y + 5, at.x + 5, at.y + 15); // on the mountain itself: ten blocks down
        drag(at.x + 24, at.y + 10, at.x + 48, at.y + 10); // the right handle: twice as wide
        press(KeyEvent.VK_ENTER);
        assertEquals(TERRAIN + 50f, dimension.getHeightAt(60, 70), 0.5f);
        assertTrue(dimension.getHeightAt(90, 70) > TERRAIN + 5, "wider");
        assertEquals(TERRAIN, dimension.getHeightAt(60, 92), "not higher on the map");
        assertEquals(TERRAIN, dimension.getHeightAt(60, 48));
    }

    @Test
    void aNegativeHeightDigsAHole() throws Exception {
        placeMountain();
        SwingUtilities.invokeAndWait(() -> brush.setStrength(-30));
        press(KeyEvent.VK_ENTER);
        assertEquals(TERRAIN - 30f, dimension.getHeightAt(60, 60), 0.5f);
    }

    private double strength() {
        return brush.modeNumber().getter().getAsDouble();
    }

    /** As in the Path Tool: a click on the node goes on to the next editor. */
    @Test
    void clickingTheNodeSwitchesToItsStrengthAndBack() throws Exception {
        Point at = placeMountain();
        dragGauge(at, 50, 70);
        assertEquals(50, strength(), "the Transform editor has no gauge");
        click(at.x, at.y);
        dragGauge(at, 50, 70);
        assertEquals(70, strength());
        click(at.x, at.y);
        dragGauge(at, strength(), 0);
        assertEquals(70, strength(), "back in Transform");
        press(KeyEvent.VK_ENTER);
        assertEquals(TERRAIN + strength(), dimension.getHeightAt(60, 60), 0.5f);
    }

    /** Along the gauge of a node at {@code node}, from one strength to another. */
    private void dragGauge(Point node, double from, double to) throws Exception {
        double scale = Math.min(3, 240 / Math.abs(from)); // pixels per block, the same during a drag
        drag(node.x + 40, node.y - from * scale, node.x + 40, node.y - to * scale);
    }

    @Test
    void theGaugeGoesBelowTheGroundAndTheNodeStillMoves() throws Exception {
        Point at = placeMountain();
        click(at.x, at.y);
        drag(at.x, at.y, at.x, at.y + 10); // on the node: moves it instead of clicking
        dragGauge(new Point(at.x, at.y + 10), 50, -20);
        assertEquals(-20, strength());
        press(KeyEvent.VK_ENTER);
        assertEquals(TERRAIN + strength(), dimension.getHeightAt(60, 70), 0.5f);
    }

    @Test
    void theStrengthGoesFromMinusToPlus2000() throws Exception {
        Point at = placeMountain();
        click(at.x, at.y);
        SwingUtilities.invokeAndWait(() -> brush.setStrength(1000));
        dragGauge(at, 1000, 1500);
        assertEquals(1500, strength(), 5);
        dragGauge(at, strength(), 5000);
        assertEquals(2000, strength(), "the end");
        dragGauge(at, 2000, -5000);
        assertEquals(-2000, strength());
        type('1', '2', '3', '4', '\n');
        assertEquals(1234, strength());
        type('2', '0', '0', '0', '-', '\n'); // alone, - is WorldPainter's key for a smaller brush
        assertEquals(-2000, strength());
    }

    /** As the Path Tool's pivot, which the anchor is. */
    @Test
    void theAnchorSelectsTheGroundTheMountainRisesFrom() throws Exception {
        for (int y = 0; y < SIZE; y++)
            for (int x = 82; x < 100; x++)
                dimension.setHeightAt(x, y, 50f); // a valley beside the mountain
        Point at = placeMountain();
        settle();
        assertEquals(TERRAIN + 50f, dimension.getHeightAt(60, 60), 0.5f, "the node's ground at first");
        drag(at.x, at.y + 34, at.x + 30, at.y); // the crosshair hangs below the node
        settle();
        assertEquals(100f, dimension.getHeightAt(60, 60), 0.5f, "50 above the valley");
        assertEquals(50f, dimension.getHeightAt(90, 60), "the anchor changes nothing where it is");
        drag(at.x, at.y, at.x - 5, at.y);
        settle();
        assertEquals(100f, dimension.getHeightAt(55, 60), 0.5f, "it travels with the mountain");
        drag(at.x - 5, at.y, at.x - 25, at.y);
        settle();
        assertEquals(TERRAIN + 50f, dimension.getHeightAt(35, 60), 0.5f, "out of the valley");
        drag(at.x - 25, at.y, at.x - 5, at.y);
        click(at.x + 25, at.y);
        click(at.x + 25, at.y);
        settle();
        assertEquals(TERRAIN + 50f, dimension.getHeightAt(55, 60), 0.5f, "a double click puts it back");
    }

    @Test
    void anAnchorOffTheMapRaisesNothing() throws Exception {
        int[] ground = heights();
        Point at = placeMountain();
        drag(at.x, at.y + 34, at.x - 90, at.y);
        settle();
        assertArrayEquals(ground, heights());
        press(KeyEvent.VK_ENTER);
        assertTrue(brush.placed().isPlaced());
        SwingUtilities.invokeAndWait(() -> brush.setAddsToTerrain(true)); // needs no anchor
        press(KeyEvent.VK_ENTER);
        assertEquals(TERRAIN + 50f, dimension.getHeightAt(60, 60), 0.5f);
    }

    /** Above the map's top the mountain is cut off, not squashed. */
    @Test
    void aStrongerMountainIsSteeperEvenWhereTheMapEnds() throws Exception {
        placeMountain();
        SwingUtilities.invokeAndWait(() -> brush.setStrength(400));
        settle();
        float side = dimension.getHeightAt(76, 60);
        assertEquals(dimension.getMaxHeight() - 1, dimension.getHeightAt(60, 60));
        SwingUtilities.invokeAndWait(() -> brush.setStrength(2000));
        settle();
        assertEquals(dimension.getMaxHeight() - 1, dimension.getHeightAt(60, 60));
        assertTrue(dimension.getHeightAt(76, 60) > side + 20, side + " -> " + dimension.getHeightAt(76, 60));
        SwingUtilities.invokeAndWait(() -> brush.setStrength(-2000));
        settle();
        assertEquals(dimension.getMinHeight(), dimension.getHeightAt(60, 60));
    }

    @Test
    void aPlacedMountainKeepsItsRadius() throws Exception {
        placeMountain();
        settle();
        int[] placed = heights();
        SwingUtilities.invokeAndWait(() -> brush.setRadius(45));
        settle();
        assertArrayEquals(placed, heights());
        press(KeyEvent.VK_ENTER);
        assertArrayEquals(placed, heights());
    }

    /**
     * Terrain heights around one position, further than the mountains there reach.
     */
    private float[] around(int centreX) {
        var heights = new float[49 * 49];
        for (int i = 0; i < heights.length; i++)
            heights[i] = dimension.getHeightAt(centreX - 24 + i % 49, 60 - 24 + i / 49);
        return heights;
    }

    /**
     * Size, rotation, strength and anchor.
     */
    @Test
    void theNextMountainRepeatsTheAppliedOne() throws Exception {
        for (int y = 0; y < SIZE; y++) // a step at the anchors: 10 lower than the rest
            for (int x : new int[]{36, 86})
                dimension.setHeightAt(x, y, TERRAIN - 10);
        SwingUtilities.invokeAndWait(() -> brush.setBrush(SymmetricBrush.COSINE_SQUARE.clone()));
        Point at = placeMountain();
        drag(at.x, at.y, at.x - 25, at.y);
        at.x -= 25;
        drag(at.x, at.y + 34, at.x + 1, at.y); // the anchor on the step
        drag(at.x + 24, at.y, at.x + 12, at.y); // the right handle: half as wide
        drag(at.x, at.y - 48, at.x + 34, at.y - 34); // the handle above: turned by 45 degrees
        SwingUtilities.invokeAndWait(() -> brush.setStrength(80));
        settle();
        press(KeyEvent.VK_ENTER);
        assertEquals(TERRAIN + 70f, dimension.getHeightAt(35, 60), 0.5f, "from its anchor");
        assertTrue(Math.abs(dimension.getHeightAt(42, 53) - dimension.getHeightAt(42, 67)) > 10, "turned");
        float[] first = around(35);
        Point next = view.worldToView(85, 60);
        click(next.x, next.y);
        settle();
        assertArrayEquals(first, around(85), 0.01f);
        press(KeyEvent.VK_ENTER);
        assertArrayEquals(first, around(85), 0.01f);
    }

    @Test
    void beforeItIsPlacedTheNextMountainTurnsAndResizesWithTheBrush() throws Exception {
        SwingUtilities.invokeAndWait(() -> brush.setBrush(SymmetricBrush.COSINE_SQUARE.clone()));
        Point at = placeMountain();
        drag(at.x + 24, at.y, at.x + 12, at.y); // the right handle: half as wide, 10 by 20
        press(KeyEvent.VK_ENTER);
        SwingUtilities.invokeAndWait(() -> {
            brush.setBrush(RotatedBrush.rotate(brush.getBrush(), 90));
            brush.setRadius(10); // half
        });
        Point next = view.worldToView(100, 60);
        click(next.x, next.y);
        settle();
        assertTrue(dimension.getHeightAt(107, 60) > TERRAIN + 1, "10 blocks from west to east");
        assertEquals(TERRAIN, dimension.getHeightAt(112, 60), "no more than that");
        assertTrue(dimension.getHeightAt(100, 63) > TERRAIN + 1, "5 from north to south");
        assertEquals(TERRAIN, dimension.getHeightAt(100, 67), "no more than that");
        float[] placedOne = around(100);
        SwingUtilities.invokeAndWait(() -> {
            brush.setRadius(30);
            brush.setBrush(RotatedBrush.rotate(SymmetricBrush.COSINE_SQUARE.clone(), 45));
        });
        settle();
        assertArrayEquals(placedOne, around(100), "a placed one keeps its radius and rotation");
        drag(next.x, next.y, next.x + 5, next.y);
        drag(next.x + 5, next.y, next.x, next.y);
        settle();
        assertArrayEquals(placedOne, around(100), 0.01f, "also when it is changed afterwards");
        press(KeyEvent.VK_ENTER);
        Point third = view.worldToView(30, 60);
        click(third.x, third.y);
        settle();
        for (int y = 45; y <= 75; y++) // around(100), without the first mountain beside it
            for (int x = -15; x <= 15; x++)
                assertEquals(dimension.getHeightAt(100 + x, y), dimension.getHeightAt(30 + x, y), 0.01f,
                        "the next one is the same, not turned by what the brush was meanwhile");
    }

    @Test
    void theSizeIsInMetresWithThousandsSeparated() throws Exception {
        Point at = placeMountain();
        assertEquals("41 × 41 m", brush.sizeText());
        mouse(MouseEvent.MOUSE_PRESSED, at.x + 20, at.y);
        mouse(MouseEvent.MOUSE_DRAGGED, at.x + 45, at.y);
        assertNotEquals("41 × 41 m", brush.sizeText(), "while it is dragged");
        assertTrue(brush.sizeText().endsWith(" × 41 m"), brush.sizeText());
        mouse(MouseEvent.MOUSE_RELEASED, at.x + 45, at.y);
        press(KeyEvent.VK_ESCAPE);
        SwingUtilities.invokeAndWait(() -> brush.setRadius(500));
        assertEquals("1,001 × 1,001 m", brush.sizeText(), "of the one a click places");
    }

    @Test
    void escWithoutAPlacedMountainGoesBackToTheBrush() throws Exception {
        Point at = placeMountain();
        drag(at.x + 24, at.y, at.x + 12, at.y); // the right handle: half as wide
        press(KeyEvent.VK_ENTER);
        Point next = view.worldToView(100, 60);
        click(next.x, next.y);
        press(KeyEvent.VK_ESCAPE); // removes only this one
        click(next.x, next.y);
        settle();
        assertEquals(TERRAIN, dimension.getHeightAt(113, 60), "still half as wide");
        press(KeyEvent.VK_ESCAPE);
        press(KeyEvent.VK_ESCAPE);
        click(next.x, next.y);
        settle();
        assertTrue(dimension.getHeightAt(113, 60) > TERRAIN + 1, "as wide as the brush");
    }

    @Test
    void worldPaintersBrushOutlineIsHiddenOnlyInPlaceMountain() throws Exception {
        mode(HeightBrush.Mode.MOUNTAIN);
        assertTrue(view.isDrawBrush());
        mode(HeightBrush.Mode.PLACE_MOUNTAIN);
        assertFalse(view.isDrawBrush());
        SwingUtilities.invokeAndWait(() -> {
            setActive(false);
            view.setDrawBrush(true); // as WorldPainter before it activates a brush tool
            setActive(true);
        });
        assertFalse(view.isDrawBrush());
        mode(HeightBrush.Mode.RAISE_LOWER);
        assertTrue(view.isDrawBrush());
    }

    /**
     * The button in the toolbar: a hill stays on the mountain or disappears in it.
     */
    @Test
    void itIsAddedToTheTerrainOrRisesFromTheBottom() throws Exception {
        var button = (AbstractButton) OperationPanel.find((Container) view.getComponent(0), "HeightBrush.Merge");
        assertFalse(button.isVisible(), "Place mountain only");
        dimension.setHeightAt(65, 60, TERRAIN + 10);
        placeMountain();
        settle();
        float flat = dimension.getHeightAt(55, 60);
        assertEquals(flat, dimension.getHeightAt(65, 60), 3f, "the bump is in the mountain");
        assertEquals("Raise from bottom", button.getText());
        SwingUtilities.invokeAndWait(button::doClick);
        assertEquals("Add to terrain", button.getText());
        settle();
        flat = dimension.getHeightAt(55, 60);
        assertEquals(flat + 10, dimension.getHeightAt(65, 60), 3f, "the bump is on it");
        assertEquals(TERRAIN + 50f, dimension.getHeightAt(60, 60), 0.5f);
        SwingUtilities.invokeAndWait(button::doClick);
        settle();
        assertEquals(dimension.getHeightAt(55, 60), dimension.getHeightAt(65, 60), 3f);
        SwingUtilities.invokeAndWait(() -> {
            button.doClick();
            brush.setStrength(-20);
        });
        press(KeyEvent.VK_ENTER);
        assertEquals(TERRAIN - 20f, dimension.getHeightAt(60, 60), 0.5f);
    }

    /**
     * WorldPainter's 8 bits have 5 steps in this 16 bit image, almost a block high
     * each here.
     */
    @ParameterizedTest
    @EnumSource(value = HeightBrush.Mode.class, names = {"RAISE_LOWER", "FLATTEN", "MOUNTAIN", "PLACE_MOUNTAIN"})
    void a16BitBrushLeavesNoSteps(HeightBrush.Mode mode, @TempDir Path folder) throws Exception {
        var image = new BufferedImage(100, 100, BufferedImage.TYPE_USHORT_GRAY);
        for (int y = 0; y < 100; y++)
            for (int x = 0; x < 100; x++)
                image.getRaster().setSample(x, y, 0, (int) (65535 * (0.98 + 0.02 * x / 99)));
        File file = folder.resolve("ramp.png").toFile();
        ImageIO.write(image, "png", file);
        mode(mode);
        SwingUtilities.invokeAndWait(() -> {
            brush.setBrush(new BitmapBrush(file));
            brush.setRadius(40);
            brush.setLevel(1);
            brush.setAutoTarget(false);
            brush.setTarget(TERRAIN + 200);
            brush.setStrength(200);
        });
        if (mode == HeightBrush.Mode.PLACE_MOUNTAIN) {
            SwingUtilities.invokeAndWait(() -> {
                view.setSize(900, 700);
                view.moveTo(new Point(60, 60));
            });
            SwingUtilities.invokeAndWait(() -> {
            }); // the view settles on its new size
            Point at = view.worldToView(60, 60);
            click(at.x, at.y);
            press(KeyEvent.VK_ENTER);
        } else
            stroke(60, 60, false, switch (mode) {
                case MOUNTAIN -> 150;
                case FLATTEN -> 1; // more make it even
                default -> 25;
            });
        float lowest = dimension.getHeightAt(25, 60), highest = dimension.getHeightAt(95, 60), steepest = 0;
        assertTrue(lowest > TERRAIN + 20, "raised to " + lowest);
        for (int x = 25; x < 95; x++)
            steepest = Math.max(steepest, Math.abs(dimension.getHeightAt(x + 1, 60) - dimension.getHeightAt(x, 60)));
        assertTrue(steepest < 0.2, "from " + lowest + " to " + highest + " with a step of " + steepest);
    }

    /**
     * WorldPainter's rotated brushes calculate all strengths anew for every radius.
     */
    @Test
    void theMouseWheelDoesNotCalculateRotatedBrushes() throws Exception {
        var reads = new AtomicInteger();
        var square = new AbstractBrush("Counting") {
            private int radius = 5;

            @Override
            public float getStrength(int dx, int dy) {
                return getFullStrength(dx, dy);
            }

            @Override
            public float getFullStrength(int dx, int dy) {
                reads.incrementAndGet();
                return 1;
            }

            @Override
            public int getRadius() {
                return radius;
            }

            @Override
            public void setRadius(int radius) {
                this.radius = radius;
            }

            @Override
            public float getLevel() {
                return 1;
            }

            @Override
            public void setLevel(float level) {
            }

            @Override
            public BrushShape getBrushShape() {
                return BrushShape.SQUARE;
            }
        };
        mode(HeightBrush.Mode.RAISE_LOWER);
        SwingUtilities.invokeAndWait(() -> {
            brush.setBrush(RotatedBrush.rotate(square, 45));
            int before = reads.get();
            for (int radius = 6; radius <= 20; radius++)
                brush.setRadius(radius);
            assertEquals(before, reads.get());
        });
        stroke(60, 60, false, 1);
        assertTrue(dimension.getHeightAt(86, 60) > TERRAIN, "its corner at the last radius");
        assertEquals(TERRAIN, dimension.getHeightAt(76, 76), "turned");
        assertEquals(TERRAIN, dimension.getHeightAt(92, 60));
    }

    @Test
    void escWhileDraggingTheGaugeRestoresTheStrength() throws Exception {
        Point at = placeMountain();
        click(at.x, at.y);
        mouse(MouseEvent.MOUSE_PRESSED, at.x + 40, at.y - 150);
        mouse(MouseEvent.MOUSE_DRAGGED, at.x + 40, at.y - 210);
        assertEquals(70, strength());
        press(KeyEvent.VK_ESCAPE);
        assertEquals(50, strength());
        assertTrue(brush.placed().isPlaced(), "only the drag ends");
        mouse(MouseEvent.MOUSE_DRAGGED, at.x + 40, at.y - 240);
        assertEquals(50, strength());
    }

    @Test
    void aMountainWhoseCentreIsOffTheMapStaysPlaced() throws Exception {
        Point at = placeMountain();
        drag(at.x, at.y, at.x - 70, at.y);
        press(KeyEvent.VK_ENTER);
        assertTrue(brush.placed().isPlaced());
        assertEquals(TERRAIN, dimension.getHeightAt(2, 60));
    }

    // ---- the brush's lines at the mouse ----

    /** How much the lines change a black map at most, 0 to 255. */
    private int lineBrightness() throws Exception {
        var brightness = new int[1];
        for (int tries = 0; tries < 3; tries++) { // the brush is read in the background
            SwingUtilities.invokeAndWait(() -> {
                var image = new BufferedImage(900, 700, BufferedImage.TYPE_INT_RGB);
                view.getComponent(0).paint(image.createGraphics());
                Point at = view.worldToView(60, 60);
                brightness[0] = 0;
                for (int y = at.y - 45; y <= at.y; y++)
                    for (int x = at.x - 45; x <= at.x + 45; x++)
                        brightness[0] = Math.max(brightness[0], image.getRGB(x, y) >> 8 & 0xFF);
            });
            Thread.sleep(150);
        }
        return brightness[0];
    }

    @Test
    void theContourIsOnDimsWhilePaintingAndCHidesIt() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            view.setSize(900, 700);
            view.moveTo(new Point(60, 60));
            brush.setRadius(40);
            brush.clearMessage();
        });
        int full = lineBrightness();
        assertTrue(full > 150, "on at first: " + full);
        SwingUtilities.invokeAndWait(() -> brush.tick(60, 60, false, true, 1f));
        assertEquals(full * 0.5, lineBrightness(), 4, "half while painting");
        SwingUtilities.invokeAndWait(brush::finished);
        assertEquals(full, lineBrightness(), "and back");
        pressC();
        assertEquals(0, lineBrightness(), "C hides it");
        assertTrue(brush.explanation().getLast().endsWith("C: show contour"));
        pressC();
        assertEquals(full, lineBrightness(), "and shows it again");
    }

    private void pressC() throws Exception {
        SwingUtilities.invokeAndWait(() -> assertTrue(
                brush.dispatchKeyEvent(new KeyEvent(view, KeyEvent.KEY_PRESSED, 0, 0, KeyEvent.VK_C, 'c'))));
    }

    @Test
    void ctrlCStaysWithWorldPainter() throws Exception {
        SwingUtilities.invokeAndWait(() -> assertFalse(brush.dispatchKeyEvent(
                new KeyEvent(view, KeyEvent.KEY_PRESSED, 0, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_C, 'c'))));
        assertTrue(brush.contour());
    }
}

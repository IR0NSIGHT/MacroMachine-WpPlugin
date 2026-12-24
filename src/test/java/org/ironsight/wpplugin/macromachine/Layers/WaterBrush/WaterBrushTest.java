package org.ironsight.wpplugin.macromachine.Layers.WaterBrush;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.awt.Point;
import java.awt.event.KeyEvent;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pepsoft.worldpainter.BrushControl;
import org.pepsoft.worldpainter.Dimension;
import org.pepsoft.worldpainter.MapDragControl;
import org.pepsoft.worldpainter.WorldPainterView;

/** Typing a number over the map, as in the other MacroMachine map tools. */
class WaterBrushTest
{
    private Dimension dimension;
    private TestView view;
    private WaterBrush brush;

    @BeforeEach
    void setUp() throws Exception {
        dimension = WaterStrokeTest.dryLand();
        view = new TestView(dimension);
        brush = new WaterBrush();
        SwingUtilities.invokeAndWait(() -> {
            brush.setView(view);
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
    void typingInFlattenSetsTheTarget() throws Exception {
        SwingUtilities.invokeAndWait(() -> brush.setMode(WaterBrush.Mode.FLATTEN));
        type(KeyEvent.VK_7, KeyEvent.VK_6, KeyEvent.VK_ENTER);
        assertEquals(76, brush.target());
    }

    @Test
    void tabCyclesRaiseLowerFlattenAndFlattenUpDown() throws Exception {
        type(KeyEvent.VK_TAB);
        assertEquals(WaterBrush.Mode.FLATTEN, brush.mode());
        type(KeyEvent.VK_TAB);
        assertEquals(WaterBrush.Mode.FLATTEN_UP_DOWN, brush.mode());
        type(KeyEvent.VK_7, KeyEvent.VK_1, KeyEvent.VK_ENTER);
        assertEquals(71, brush.target(), "Flatten up/down takes a typed target too");
        type(KeyEvent.VK_TAB);
        assertEquals(WaterBrush.Mode.RAISE_LOWER, brush.mode());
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

    /** A map view without WorldPainter's main window. */
    private static final class TestView extends WorldPainterView
    {
        private Dimension dimension;
        private boolean dragInhibited;
        private int radius = 10, rotation;

        TestView(Dimension dimension) {
            super(false, false);
            this.dimension = dimension;
        }

        @Override
        public Dimension getDimension() {
            return dimension;
        }

        @Override
        public void setDimension(Dimension dimension) {
            this.dimension = dimension;
        }

        @Override
        public void updateStatusBar(int x, int y) {
        }

        @Override
        public boolean isDrawBrush() {
            return false;
        }

        @Override
        public void setDrawBrush(boolean drawBrush) {
        }

        @Override
        public MapDragControl getMapDragControl() {
            return new MapDragControl() {
                @Override
                public boolean isMapDraggingInhibited() {
                    return dragInhibited;
                }

                @Override
                public void setMapDraggingInhibited(boolean inhibited) {
                    dragInhibited = inhibited;
                }
            };
        }

        @Override
        public BrushControl getBrushControl() {
            return new BrushControl() {
                @Override
                public int getRadius() {
                    return radius;
                }

                @Override
                public void setRadius(int newRadius) {
                    radius = newRadius;
                }

                @Override
                public void increaseRadius(int amount) {
                    radius += amount;
                }

                @Override
                public void increaseRadiusByOne() {
                    radius++;
                }

                @Override
                public void decreaseRadius(int amount) {
                    radius = Math.max(0, radius - amount);
                }

                @Override
                public void decreaseRadiusByOne() {
                    decreaseRadius(1);
                }

                @Override
                public int getRotation() {
                    return rotation;
                }

                @Override
                public void setRotation(int newRotation) {
                    rotation = newRotation;
                }
            };
        }
    }
}

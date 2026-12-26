package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import javax.swing.AbstractButton;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.ironsight.wpplugin.macromachine.Gui.OperationPanel;
import org.ironsight.wpplugin.macromachine.Layers.HeightBrush.HeightBrush;
import org.ironsight.wpplugin.macromachine.operations.ValueProviders.TestDimension;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pepsoft.worldpainter.DefaultPlugin;
import org.pepsoft.worldpainter.Terrain;
import org.pepsoft.worldpainter.brushes.Brush;
import org.pepsoft.worldpainter.brushes.RotatedBrush;
import org.pepsoft.worldpainter.brushes.SymmetricBrush;

/** Choosing a brush from the grid, with either brush tool. */
class BrushPickerTest
{
    private static final Brush ROUND = SymmetricBrush.COSINE_CIRCLE, SQUARE = SymmetricBrush.CONSTANT_SQUARE,
            SPIKE = SymmetricBrush.SPIKE_CIRCLE;

    private TestMapView view;
    private HeightBrush tool;
    private BrushLibrary library;

    @BeforeEach
    void setUp() throws Exception {
        view = new TestMapView(TestDimension.createDimension(new TestDimension.DimensionParams(
                new Rectangle(0, 0, 128, 128), -64, 320, 70, 1, 62, DefaultPlugin.JAVA_ANVIL_1_19, Terrain.GRASS)));
        view.setSize(1200, 800);
        tool = new HeightBrush();
        SwingUtilities.invokeAndWait(() -> {
            library = new BrushLibrary() {
                @Override
                public List<Entry> brushes() {
                    return List.of(new Entry(ROUND, "WorldPainter"), new Entry(SQUARE, "WorldPainter"),
                            new Entry(SPIKE, "My peaks"));
                }

                @Override
                public void select(Brush brush) {
                    tool.setBrush(brush); // as WorldPainter does for the active tool
                }

                @Override
                public void reload(Set<Path> images) {
                }
            };
            tool.setBrushLibrary(library);
            tool.setView(view);
            tool.setBrush(ROUND);
            tool.setRadius(6);
            setActive(true);
            tool.hover(new Point(10, 10));
            tool.openPicker();
        });
        folder("All folders"); // the picker stays as the last test left it
        search("");
    }

    @AfterEach
    void tearDown() throws Exception {
        SwingUtilities.invokeAndWait(() -> setActive(false));
    }

    private void setActive(boolean active) {
        try {
            tool.setActive(active);
        } catch (Exception exception) {
            throw new AssertionError(exception);
        }
    }

    private void click(int item) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var picker = (BrushPicker) tool.picker();
            var tile = picker.tileBounds(item);
            for (int id : new int[]{MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED})
                picker.dispatchEvent(new MouseEvent(picker, id, 0, InputEvent.BUTTON1_DOWN_MASK, tile.x + 20,
                        tile.y + 20, 1, false, MouseEvent.BUTTON1));
        });
    }

    private void search(String text) throws Exception {
        SwingUtilities
                .invokeAndWait(() -> ((JTextField) OperationPanel.find(tool.picker(), "HeightBrush.BrushPicker.Search"))
                        .setText(text));
    }

    private void folder(String name) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (var item : ((BrushPicker) tool.picker()).folderMenu().getComponents())
                if (((AbstractButton) item).getText().equals(name))
                    ((AbstractButton) item).doClick(0);
        });
    }

    /** For the session, in both brush tools. */
    @Test
    void thePickerOpensAsItWasClosed() throws Exception {
        folder("My peaks");
        search("spi");
        SwingUtilities.invokeAndWait(() -> tool.picker().brightToggle().doClick(0));
        click(2);
        click(2); // chosen and closed
        try {
            var other = new HeightBrush();
            SwingUtilities.invokeAndWait(() -> {
                setActive(false);
                other.setBrushLibrary(library);
                other.setView(view);
                tool = other;
                setActive(true);
                tool.openPicker();
            });
            assertEquals(List.of(2), tool.picker().visibleItems());
            assertTrue(tool.picker().brightToggle().isSelected());
            search("");
            assertEquals(List.of(2), tool.picker().visibleItems(), "still only the folder's brushes");
        } finally {
            SwingUtilities.invokeAndWait(() -> tool.picker().brightToggle().setSelected(false));
        }
    }

    private boolean press(int key, char character) throws Exception {
        var handled = new boolean[1];
        SwingUtilities.invokeAndWait(() -> handled[0] = tool
                .dispatchKeyEvent(new KeyEvent(view, KeyEvent.KEY_PRESSED, 0, 0, key, character)));
        return handled[0];
    }

    @Test
    void opensWithTheBrushInUseAndADoubleClickChoosesAnother() throws Exception {
        assertEquals(0, tool.picker().selectedItem());
        click(1);
        assertEquals(1, tool.picker().selectedItem());
        assertSame(ROUND, tool.getBrush(), "one click only selects");
        click(1);
        assertNull(tool.picker(), "chosen and closed");
        assertSame(SQUARE, tool.getBrush());
    }

    @Test
    void aRotatedBrushIsFoundByItsShape() throws Exception {
        SwingUtilities.invokeAndWait(() -> tool.setBrush(RotatedBrush.rotate(SQUARE, 45)));
        assertEquals(1, tool.picker().selectedItem());
    }

    @Test
    void theSearchFindsNamesAndFolders() throws Exception {
        search("peaks");
        assertEquals(List.of(2), tool.picker().visibleItems());
        search("square");
        assertEquals(List.of(1), tool.picker().visibleItems());
        search("square peaks");
        assertEquals(List.of(), tool.picker().visibleItems());
    }

    @Test
    void keysBelongToThePickerWhileItIsOpen() throws Exception {
        String mode = ((BrushMode) tool.mode()).title();
        assertFalse(press(KeyEvent.VK_TAB, '\t'));
        assertEquals(mode, ((BrushMode) tool.mode()).title(), "Tab does not switch the mode behind the picker");
        press(KeyEvent.VK_ESCAPE, KeyEvent.CHAR_UNDEFINED);
        assertNull(tool.picker());
        assertSame(ROUND, tool.getBrush());
        SwingUtilities.invokeAndWait(tool::openPicker);
        click(2);
        press(KeyEvent.VK_ENTER, '\n');
        assertSame(SPIKE, tool.getBrush());
    }

    @Test
    void theHeightOfThePicturesIsTheSameForBothBrushTools() throws Exception {
        var height = (JSpinner) OperationPanel.find(tool.picker(), "HeightBrush.BrushPicker.Height");
        assertEquals(50, height.getValue());
        var other = new BrushPicker("Other", () -> ROUND, () -> {
        });
        try {
            SwingUtilities.invokeAndWait(() -> {
                height.setValue(120);
                other.open(new BrushLibrary() {
                    @Override
                    public List<Entry> brushes() {
                        return List.of(new Entry(ROUND, "WorldPainter"));
                    }

                    @Override
                    public void select(Brush brush) {
                    }

                    @Override
                    public void reload(Set<Path> images) {
                    }
                });
            });
            assertEquals(120, ((JSpinner) OperationPanel.find(other, "Other.Height")).getValue());
        } finally {
            SwingUtilities.invokeAndWait(() -> height.setValue(50));
        }
    }

    /**
     * Pixels from the ground to the peak in the cross-section of the round brush.
     */
    private int crossSectionHeight(int percent) throws Exception {
        var picker = (BrushPicker) tool.picker();
        var height = (JSpinner) OperationPanel.find(picker, "HeightBrush.BrushPicker.Height");
        var tile = new Rectangle(0, 0, 300, 600);
        var image = new BufferedImage(300, 600, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 100 && image.getRGB(150, 150) >>> 24 != 255; i++) { // made in the background
            SwingUtilities.invokeAndWait(() -> {
                height.setValue(percent);
                picker.paintBrush(image.createGraphics(), tile, ROUND, picker);
            });
            Thread.sleep(20);
        }
        int strip = BrushPicker.pictureRect(tile).y + BrushPicker.pictureRect(tile).height + 6;
        int top = strip;
        while (image.getRGB(150, top) >>> 24 != 255)
            top++;
        assertTrue(top > strip, "stays in its strip");
        return BrushPicker.nameTop(tile) - 6 - 3 - top;
    }

    @Test
    void theCrossSectionIsAsHighAsSet() throws Exception {
        try {
            int at50 = crossSectionHeight(50);
            assertEquals(50.0 * 284 / 255, at50, 2, "to scale: the brush is 255 blocks and 284 pixels wide");
            assertEquals(at50 * 0.4, crossSectionHeight(20), 2);
            assertTrue(crossSectionHeight(200) > at50, "narrower instead of out of the strip");
        } finally {
            crossSectionHeight(50);
        }
    }

    @Test
    void typingAHeightIsNoShortcutAndEscCloses() throws Exception {
        var height = (JSpinner) OperationPanel.find(tool.picker(), "HeightBrush.BrushPicker.Height");
        var field = ((JSpinner.DefaultEditor) height.getEditor()).getTextField();
        var digit = new KeyEvent(field, KeyEvent.KEY_PRESSED, 0, 0, KeyEvent.VK_8, '8');
        SwingUtilities.invokeAndWait(() -> {
            for (var listener : field.getKeyListeners())
                listener.keyPressed(digit);
        });
        assertTrue(digit.isConsumed(), "8 would set WorldPainter's intensity");
        SwingUtilities.invokeAndWait(() -> {
            for (var listener : field.getKeyListeners())
                listener.keyPressed(
                        new KeyEvent(field, KeyEvent.KEY_PRESSED, 0, 0, KeyEvent.VK_ESCAPE, KeyEvent.CHAR_UNDEFINED));
        });
        assertNull(tool.picker());
    }

    @Test
    void switchingToolsClosesThePicker() throws Exception {
        assertNotNull(tool.picker());
        SwingUtilities.invokeAndWait(() -> {
            setActive(false);
            setActive(true);
        });
        assertNull(tool.picker());
    }

    @Test
    void drawingThePickerLeavesTheBrushesAsTheyAre() throws Exception {
        float edge = SQUARE.getFullStrength(6, 6);
        for (int i = 0; i < 20; i++) { // the pictures are made in the background
            SwingUtilities.invokeAndWait(() -> tool.picker()
                    .paint(new BufferedImage(1200, 800, BufferedImage.TYPE_INT_ARGB).createGraphics()));
            Thread.sleep(10);
        }
        assertEquals(6, ROUND.getRadius());
        assertEquals(edge, SQUARE.getFullStrength(6, 6));
    }
}

package org.ironsight.wpplugin.macromachine.Layers.PathBuilder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import javax.swing.JComboBox;
import javax.swing.JSpinner;
import javax.swing.JToggleButton;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.RiverbedEditor.Grip;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.RiverbedShape.Handle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class RiverbedEditorTest
{
    private final RiverbedSettings settings = new RiverbedSettings();
    private final RiverbedEditor editor = settings.editor();

    /** Straight down to the middle, half as deep as wide. */
    static final Riverbed STRAIGHT = new Riverbed(
            new RiverbedShape(new Handle(1 / 3f, 1 / 3f), new Handle(2 / 3f, 2 / 3f)), new RiverDepth(0.5f, false));

    RiverbedEditorTest() {
        editor.setSize(560, 300);
        editor.setRiverbed(STRAIGHT);
    }

    @Test
    void theDefaultIsAnSCurveThreeTimesAsWideAsDeep() {
        assertEquals(4, Riverbed.DEFAULT.depth().blocks(12), 1e-5f);
        var shape = Riverbed.DEFAULT.shape();
        assertEquals(0.5, shape.depthAt(0.5), 1e-6);
        // level at both ends, and the same upside down
        assertTrue(shape.depthAt(0.05) < 0.01);
        for (double position = 0; position <= 0.5; position += 0.05)
            assertEquals(1 - shape.depthAt(1 - position), shape.depthAt(position), 1e-6);
    }

    @Test
    void anInheritedBedHasOnlyItsWidthToEdit() {
        editor.setInherited(true);
        for (var grip : Grip.values()) {
            drag(grip, 40, 40);
            assertEquals(STRAIGHT, editor.riverbed(), grip.toString());
            assertEquals(grip == Grip.BANK, editor.riverWidth() != 16, grip.toString());
            editor.setRadius(8);
        }
    }

    /** One block deeper for every block towards the middle, never dry. */
    @ParameterizedTest
    @ValueSource(floats = {1, 3, 7, 8, 11, 13, 4.5f, 29, 100})
    void aStraightBedFallsABlockForABlock(float radius) {
        for (float distance = 0.5f; distance <= radius; distance++)
            assertEquals(Math.max(1, Math.round(radius - distance)), STRAIGHT.blocksAt(radius, distance),
                    "distance " + distance);
    }

    @Test
    void depthIsBlocksOrAShareOfTheWidth() {
        var third = new RiverDepth(1 / 3f, false);
        assertEquals(4, third.blocks(12), 1e-5f);
        assertEquals(10, third.blocks(30), 1e-5f);
        assertEquals(1, third.blocks(2), "never dry");
        var four = new RiverDepth(4, true);
        assertEquals(4, four.blocks(12));
        assertEquals(4, four.blocks(30));
    }

    @Test
    void theFormStaysTheSameAtEveryDepth() {
        var shape = new RiverbedShape(new Handle(0.1f, 0.9f), new Handle(0.5f, 1));
        for (float blocks : new float[]{8, 16, 40})
            for (float distance : new float[]{0, 5, 10, 18, 20})
                assertEquals(0.5 + shape.depthAt(1 - distance / 20.0) * (blocks - 0.5),
                        new Riverbed(shape, new RiverDepth(blocks, true)).depthAt(20, distance), 1 / 128d);
        assertEquals(0, shape.depthAt(0));
        assertEquals(1, shape.depthAt(1));
        // handles past each other: still one depth everywhere, without jumps
        var steep = new RiverbedShape(new Handle(1, 0), new Handle(0, 1));
        assertEquals(0.5, steep.depthAt(0.5), 1e-3);
        for (double position = 0; position < 1; position += 0.01)
            assertTrue(steep.depthAt(position + 0.01) >= steep.depthAt(position));
    }

    @ParameterizedTest
    @EnumSource(Grip.class)
    void everyGripChangesOnlyItsOwn(Grip grip) {
        var before = new Riverbed(RiverbedShape.DEFAULT, new RiverDepth(8, true));
        editor.setRiverbed(before);
        drag(grip, 30, 40);
        var after = editor.riverbed();
        assertEquals(grip == Grip.MIDDLE, !before.depth().equals(after.depth()));
        assertEquals(grip == Grip.BANK_HANDLE || grip == Grip.MIDDLE_HANDLE, !before.shape().equals(after.shape()));
        assertEquals(grip == Grip.BANK, editor.riverWidth() != 16);
    }

    @Test
    void handlesFollowTheMouseBetweenBankAndMiddle() {
        Point bank = editor.pointOf(Grip.BANK), middle = editor.pointOf(Grip.MIDDLE);
        Point from = editor.pointOf(Grip.BANK_HANDLE);
        drag(Grip.BANK_HANDLE, (bank.x + middle.x) / 2 - from.x, middle.y - from.y);
        var handle = editor.riverbed().shape().bankHandle();
        assertEquals(0.5f, handle.position(), 0.01f);
        assertEquals(1, handle.depth(), 0.02f);
        // across the middle and out of the water: stopped at both
        drag(Grip.BANK_HANDLE, 2000, -2000);
        assertEquals(new Handle(1, 0), editor.riverbed().shape().bankHandle());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void theBankMovesOnlySidewaysAndTheDepthStays(boolean absolute) {
        editor.setRiverbed(new Riverbed(RiverbedShape.DEFAULT, RiverDepth.ofBlocks(8, absolute, 16)));
        Point bank = editor.pointOf(Grip.BANK), middle = editor.pointOf(Grip.MIDDLE);
        int block = (middle.x - bank.x) / 8;
        press(bank);
        send(MouseEvent.MOUSE_DRAGGED, new Point(bank.x, bank.y + 80), InputEvent.BUTTON1_DOWN_MASK);
        assertEquals(bank, editor.pointOf(Grip.BANK));
        assertEquals(16, editor.riverWidth());
        for (int blocks : new int[]{-3, 5, -1}) {
            send(MouseEvent.MOUSE_DRAGGED, new Point(bank.x + blocks * block, bank.y + 80),
                    InputEvent.BUTTON1_DOWN_MASK);
            assertEquals(16 - 2 * blocks, editor.riverWidth());
            assertEquals(middle, editor.pointOf(Grip.MIDDLE), "the bottom stays");
            assertEquals(bank.y, editor.pointOf(Grip.BANK).y);
        }
        send(MouseEvent.MOUSE_RELEASED, bank, 0);
        assertEquals(absolute, editor.riverbed().depth().absoluteDepth());
        assertEquals(absolute ? 8 : 18 / 8d, (double) ((JSpinner) find(settings, "PathTool.RiverDepth")).getValue(),
                1e-5);

        drag(Grip.BANK, 2000, 0);
        assertEquals(2, editor.riverWidth(), "stops before the middle");
        for (int i = 0; i < 60; i++)
            drag(Grip.BANK, -2000, 0);
        assertEquals(2 * RiverbedEditor.MAX_RADIUS, editor.riverWidth());
        assertEquals(8, editor.riverbed().depth().blocks(editor.riverWidth()), 1e-4f);
        assertEquals(RiverbedShape.DEFAULT, editor.riverbed().shape());
    }

    @Test
    void aHandleOnItsEndCanBePulledAwayAgain() {
        editor.setRiverbed(new Riverbed(new RiverbedShape(new Handle(0, 0), new Handle(1, 1)), RiverDepth.DEFAULT));
        drag(Grip.BANK_HANDLE, 60, 60);
        drag(Grip.MIDDLE_HANDLE, -60, 0);
        assertEquals(16, editor.riverWidth());
        assertTrue(editor.riverbed().shape().bankHandle().position() > 0.1f);
        assertTrue(editor.riverbed().shape().middleHandle().position() < 0.9f);
        assertEquals(RiverDepth.DEFAULT, editor.riverbed().depth());
    }

    @Test
    void theDepthRowSaysThreeTimesAsWideOrFourBlocks() {
        var depth = (JSpinner) find(settings, "PathTool.RiverDepth");
        var unit = (JComboBox<?>) find(settings, "PathTool.RiverDepthUnit");
        editor.setRadius(6);
        assertEquals(1, unit.getSelectedIndex());
        assertEquals(2d, depth.getValue());
        depth.setValue(3d);
        assertEquals(new RiverDepth(1 / 3f, false), editor.riverbed().depth());

        unit.setSelectedIndex(0); // 12 wide, a third of it deep
        assertEquals(new RiverDepth(4, true), editor.riverbed().depth());
        assertEquals(4d, depth.getValue());
        editor.setRadius(15);
        assertEquals(new RiverDepth(4, true), editor.riverbed().depth(), "whatever the width");

        drag(Grip.MIDDLE, 0, 40);
        assertTrue(editor.riverbed().depth().absoluteDepth());
        assertEquals((double) editor.riverbed().depth().depth(), depth.getValue());
        assertEquals(0, (double) depth.getValue() % 1, "whole blocks");

        depth.setValue(10d);
        unit.setSelectedIndex(1); // 30 wide
        assertEquals(3d, (double) depth.getValue(), 1e-5);
    }

    @Test
    void changingBlocksToARelationChangesNothingInTheEditor() {
        var unit = (JComboBox<?>) find(settings, "PathTool.RiverDepthUnit");
        // depths on halves of blocks, where the smallest error shows
        var shape = new RiverbedShape(new Handle(1 / 3f, 0.5f), new Handle(2 / 3f, 0.625f));
        for (int radius = 1; radius <= 40; radius++)
            for (int blocks = 1; blocks <= RiverDepth.MAX_BLOCKS; blocks++) {
                editor.setRadius(radius);
                editor.setRiverbed(new Riverbed(shape, new RiverDepth(blocks, true)));
                String before = blocks(radius);
                Point middle = editor.pointOf(Grip.MIDDLE), bank = editor.pointOf(Grip.BANK);
                unit.setSelectedIndex(1);
                String river = blocks + " deep, " + 2 * radius + " wide";
                assertEquals(false, editor.riverbed().depth().absoluteDepth());
                assertEquals(before, blocks(radius), river);
                assertEquals(middle, editor.pointOf(Grip.MIDDLE), river);
                assertEquals(bank, editor.pointOf(Grip.BANK), river);
                unit.setSelectedIndex(0);
                assertEquals(new RiverDepth(blocks, true), editor.riverbed().depth(), river);
            }
    }

    private String blocks(int radius) {
        var blocks = new StringBuilder();
        for (float distance = 0.5f; distance <= radius; distance++)
            blocks.append(editor.riverbed().blocksAt(radius, distance)).append(' ');
        return blocks.toString();
    }

    @Test
    void withoutTheOverlayThereAreOnlyBlocks() {
        assertTrue(curvePixels() > 100);
        ((JToggleButton) find(settings, "PathTool.RiverbedOverlay")).doClick();
        assertEquals(0, curvePixels());
        var before = editor.riverbed();
        for (var grip : Grip.values())
            drag(grip, 20, 40);
        assertEquals(before, editor.riverbed());
        assertEquals(16, editor.riverWidth());
    }

    @Test
    void theShallowestShoreIsHalfABlockDeep() {
        // both ends of the bank's handle at the bank's height: as flat as it gets
        drag(Grip.BANK_HANDLE, 60, -500);
        editor.setRiverbed(new Riverbed(editor.riverbed().shape(), new RiverDepth(5, true)));
        assertEquals(0, editor.riverbed().shape().bankHandle().depth());
        assertEquals(editor.pointOf(Grip.BANK).y, editor.pointOf(Grip.BANK_HANDLE).y);
        assertEquals(61, editor.bedAt(7.5f), "a block of water");
        ((JToggleButton) find(settings, "PathTool.RiverbedFractions")).doClick();
        assertEquals(61.5, editor.bedAt(8));
        assertEquals(61.5, editor.bedAt(7.5f), 1 / 8d);
    }

    @ParameterizedTest
    @EnumSource(Grip.class)
    void aPressedGripShowsTheWaysItCanMove(Grip grip) {
        Point at = editor.pointOf(grip);
        int reach = RiverbedEditor.ARROW_REACH;
        var ways = new Point[]{new Point(-reach, 0), new Point(reach, 0), new Point(0, -reach), new Point(0, reach)};
        for (var way : ways)
            assertEquals(false, isWhite(at.x + way.x, at.y + way.y), "not pressed: " + way);
        press(at);
        for (var way : ways)
            assertEquals(way.x != 0 ? grip != Grip.MIDDLE : grip != Grip.BANK, isWhite(at.x + way.x, at.y + way.y),
                    way.toString());
        send(MouseEvent.MOUSE_RELEASED, at, 0);
        for (var way : ways)
            assertEquals(false, isWhite(at.x + way.x, at.y + way.y), "released: " + way);
    }

    /** Nearly: the arrows are smoothed. */
    private boolean isWhite(int x, int y) {
        var image = new BufferedImage(560, 300, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        editor.paint(g);
        g.dispose();
        var color = new java.awt.Color(image.getRGB(x, y));
        return Math.min(color.getRed(), Math.min(color.getGreen(), color.getBlue())) > 170;
    }

    private int curvePixels() {
        var image = new BufferedImage(560, 300, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        editor.paint(g);
        g.dispose();
        int count = 0;
        for (int x = 0; x < 560; x++)
            for (int y = 40; y < 300; y++) // below the button
                if (image.getRGB(x, y) == PathTool.STRIP_INACTIVE.getRGB())
                    count++;
        return count;
    }

    @Test
    void fractionsShowTheBedInLayersOfSnow() {
        var shape = new RiverbedShape(new Handle(0.1f, 0.9f), new Handle(0.5f, 1));
        editor.setRiverbed(new Riverbed(shape, new RiverDepth(5, true)));
        var button = (JToggleButton) find(settings, "PathTool.RiverbedFractions");
        assertEquals("Blocks", button.getText());
        boolean finer = false;
        for (float distance = 0.5f; distance < 8; distance++) {
            double blocks = editor.bedAt(distance);
            assertEquals(0, blocks % 1);
            button.doClick();
            double layers = editor.bedAt(distance);
            button.doClick();
            assertEquals(0, layers * 8 % 1, "eighths");
            assertEquals(62 - editor.riverbed().depthAt(8, distance), layers, 1 / 16d);
            assertEquals(blocks, layers, 0.5 + 1 / 16d);
            finer |= blocks != layers;
        }
        assertTrue(finer);
        button.doClick();
        assertEquals("Fractions", button.getText());
    }

    private static Component find(Container container, String name) {
        for (Component child : container.getComponents()) {
            if (name.equals(child.getName()))
                return child;
            if (child instanceof Container inner && find(inner, name) instanceof Component found)
                return found;
        }
        return null;
    }

    private void drag(Grip grip, int dx, int dy) {
        Point from = editor.pointOf(grip), to = new Point(from.x + dx, from.y + dy);
        press(from);
        send(MouseEvent.MOUSE_DRAGGED, to, InputEvent.BUTTON1_DOWN_MASK);
        send(MouseEvent.MOUSE_RELEASED, to, 0);
    }

    private void press(Point point) {
        send(MouseEvent.MOUSE_PRESSED, point, InputEvent.BUTTON1_DOWN_MASK);
    }

    private void send(int id, Point point, int modifiers) {
        editor.dispatchEvent(new MouseEvent(editor, id, 0, modifiers, point.x, point.y, 1, false,
                id == MouseEvent.MOUSE_DRAGGED ? MouseEvent.NOBUTTON : MouseEvent.BUTTON1));
    }
}

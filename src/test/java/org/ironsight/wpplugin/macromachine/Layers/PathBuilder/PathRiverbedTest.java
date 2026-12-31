package org.ironsight.wpplugin.macromachine.Layers.PathBuilder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import javax.swing.JComboBox;
import javax.swing.JSpinner;
import javax.swing.SwingUtilities;
import javax.vecmath.Point4f;
import org.ironsight.wpplugin.macromachine.Gui.MapToolOverlay;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.PathTool.EditMode;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.RiverbedEditor.Grip;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.RiverbedShape.Handle;
import org.ironsight.wpplugin.macromachine.operations.ValueProviders.TestDimension;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pepsoft.util.AttributeKey;
import org.pepsoft.util.undo.UndoManager;
import org.pepsoft.worldpainter.DefaultPlugin;
import org.pepsoft.worldpainter.Dimension;
import org.pepsoft.worldpainter.Terrain;

/** The Riverbed editor in the Path Tool: a bed per node, and what is carved. */
class PathRiverbedTest
{
    private static final AttributeKey<ArrayList<Float>> HANDLES = new AttributeKey<>("PATHTOOL-PATHHANDLES",
            new ArrayList<>()), RIVERBEDS = new AttributeKey<>("PATHTOOL-RIVERBEDS", new ArrayList<>());
    private static final RiverbedShape ROUND = new RiverbedShape(new Handle(0.1f, 0.9f), new Handle(0.5f, 1));

    private Dimension dimension;
    private PathToolSelectionTest.TestView view;
    private PathTool tool;

    @BeforeEach
    void openTool() throws Exception {
        onScreen(() -> {
            dimension = TestDimension.createDimension(new TestDimension.DimensionParams(new Rectangle(384, 128), -64,
                    320, 70, 42, 62, DefaultPlugin.JAVA_ANVIL_1_19, Terrain.GRASS));
            dimension.setAttribute(HANDLES,
                    new ArrayList<>(List.of(40f, 60f, 70f, 8f, 140f, 60f, 70f, 8f, 240f, 60f, 70f, 16f)), false);
            view = new PathToolSelectionTest.TestView(dimension);
            view.setSize(900, 620);
            tool = new PathTool(() -> new PathPreviewWorker(Runnable::run, Runnable::run, PathPreviewMask::calculate));
            tool.setView(view);
            tool.setActive(true);
            tool.setEditMode(EditMode.RIVERBED);
        });
    }

    @AfterEach
    void closeTool() throws Exception {
        onScreen(() -> tool.setActive(false));
    }

    @Test
    void aDragInTheViewIsSavedForTheSelectedNodeOnceTheMouseLetsGo() throws Exception {
        select(1);
        var before = tool.getCurrentPath();
        onScreen(() -> {
            Point at = editor().pointOf(Grip.MIDDLE), to = new Point(at.x, at.y + 25);
            mouse(MouseEvent.MOUSE_PRESSED, at);
            mouse(MouseEvent.MOUSE_DRAGGED, to);
            assertEquals(before, tool.getCurrentPath(), "not saved while dragging");
            assertTrue(bed(tool.movedPathForTest(), 1).depth().blocks(16) > 8, "but shown");
            mouse(MouseEvent.MOUSE_RELEASED, to);
        });
        var after = tool.getCurrentPath();
        assertTrue(bed(after, 1).depth().blocks(16) > 8);
        assertEquals(before.get(0), after.get(0));
        assertEquals(before.get(2), after.get(2));

        // the bank is the node's radius
        onScreen(() -> {
            Point at = editor().pointOf(Grip.BANK), to = new Point(at.x - 40, at.y);
            mouse(MouseEvent.MOUSE_PRESSED, at);
            mouse(MouseEvent.MOUSE_DRAGGED, to);
            mouse(MouseEvent.MOUSE_RELEASED, to);
        });
        var wider = tool.getCurrentPath();
        assertTrue(wider.get(1).w > 8);
        assertEquals(editor().riverWidth(), 2 * wider.get(1).w);
        assertEquals(bed(after, 1).depth().blocks(16), bed(wider, 1).depth().blocks(2 * wider.get(1).w), 1e-3f);
        assertEquals(8, wider.get(0).w);
    }

    @Test
    void theViewFollowsTheSelection() throws Exception {
        setBeds(Riverbed.DEFAULT, new Riverbed(ROUND, new RiverDepth(4, true)), Riverbed.DEFAULT);
        select(1);
        assertEquals(new Riverbed(ROUND, new RiverDepth(4, true)), editor().riverbed());
        assertTrue(editor().isEnabled());
        select(2);
        assertEquals(Riverbed.DEFAULT, editor().riverbed());
        assertEquals(32, editor().riverWidth());
        select();
        assertFalse(editor().isEnabled(), "nothing to edit");
        assertEquals(16, editor().riverWidth(), "node 1 to look at");

        assertTrue(find("PathTool.Riverbed").isVisible());
        assertFalse(find("PathTool.ProfileResetZoom").isVisible());
        onScreen(() -> tool.setEditMode(EditMode.HEIGHT));
        paint();
        assertFalse(find("PathTool.Riverbed").isVisible());
        assertTrue(find("PathTool.ProfileResetZoom").isVisible());
    }

    @Test
    void severalNodesGetOnlyWhatWasChanged() throws Exception {
        var four = new RiverDepth(4, true);
        var third = new RiverDepth(1 / 3f, false);
        setBeds(new Riverbed(ROUND, four), new Riverbed(ROUND, third), new Riverbed(RiverbedShape.DEFAULT, third));
        select(0, 2);
        onScreen(() -> ((JSpinner) find("PathTool.RiverDepth")).setValue(6d));
        var six = new RiverDepth(6, true);
        assertEquals(
                List.of(new Riverbed(ROUND, six), new Riverbed(ROUND, third), new Riverbed(RiverbedShape.DEFAULT, six)),
                beds());

        // every node stays as deep in the other unit: 6 of 16 and 6 of 32
        onScreen(() -> ((JComboBox<?>) find("PathTool.RiverDepthUnit")).setSelectedIndex(1));
        assertEquals(6 / 16f, beds().get(0).depth().depth());
        assertEquals(6 / 32f, beds().get(2).depth().depth());

        // the width scales: node 3 stays twice as wide as node 1
        onScreen(() -> {
            Point at = editor().pointOf(Grip.BANK), to = new Point(at.x - 40, at.y);
            mouse(MouseEvent.MOUSE_PRESSED, at);
            mouse(MouseEvent.MOUSE_DRAGGED, to);
            mouse(MouseEvent.MOUSE_RELEASED, to);
        });
        var path = tool.getCurrentPath();
        assertTrue(path.get(0).w > 8);
        assertEquals(2 * path.get(0).w, path.get(2).w, 0.1f);
        assertEquals(8, path.get(1).w);
        assertEquals(6, beds().get(2).depth().blocks(2 * path.get(2).w), 1e-3f);
    }

    @Test
    void undoTakesTheBedBackAndRedoBringsItAgain() throws Exception {
        var manager = new UndoManager();
        onScreen(() -> {
            dimension.registerUndoManager(manager);
            tool.addNode(300, 60);
            dimension.armSavePoint();
        });
        select(1);
        onScreen(() -> ((JSpinner) find("PathTool.RiverDepth")).setValue(4d));
        assertEquals(new RiverDepth(0.25f, false), beds().get(1).depth());
        onScreen(() -> assertTrue(manager.undo()));
        assertEquals(Riverbed.DEFAULT, beds().get(1));
        paint();
        assertEquals(Riverbed.DEFAULT, editor().riverbed(), "the view follows");
        onScreen(() -> assertTrue(manager.redo()));
        assertEquals(new RiverDepth(0.25f, false), beds().get(1).depth());
        onScreen(dimension::unregisterUndoManager);
    }

    @Test
    void nodesKeepTheirBedsInEveryPathEdit() throws Exception {
        Riverbed a = new Riverbed(ROUND, new RiverDepth(2, true)), b = new Riverbed(ROUND, new RiverDepth(4, true)),
                c = new Riverbed(ROUND, new RiverDepth(8, true));
        setBeds(a, b, c);
        onScreen(() -> tool.reversePath());
        assertEquals(List.of(c, b, a), beds());
        onScreen(() -> tool.reversePath());

        select(1);
        onScreen(() -> tool.addNode(200, 80));
        assertEquals(List.of(a, b, b, c), beds(), "a new node goes on like the one before");

        var cut = PathOperations.subdivide(tool.getCurrentPath(), new LinkedHashSet<>(List.of(0, 1)), 1, 1);
        assertEquals(new Riverbed(ROUND, new RiverDepth(3, true)), PathNode.riverbedOf(cut.path().get(1)));
        for (var result : List.of(
                PathOperations.randomize(tool.getCurrentPath(), new LinkedHashSet<>(List.of(1)), 5, 1),
                PathOperations.onlyDownhill(tool.getCurrentPath(), new LinkedHashSet<>(List.of(1)))))
            assertEquals(List.of(a, b, b, c), result.path().stream().map(PathNode::riverbedOf).toList());
    }

    @Test
    void worldsWithoutBedsAndEditsByAnOlderVersionGetTheDefault() throws Exception {
        assertEquals(List.of(Riverbed.DEFAULT, Riverbed.DEFAULT, Riverbed.DEFAULT), beds());
        assertEquals(List.of(), dimension.getAttribute(RIVERBEDS), "nothing to save");
        setBeds(new Riverbed(ROUND, new RiverDepth(2, true)), Riverbed.DEFAULT, Riverbed.DEFAULT);
        assertEquals(3 * Riverbed.FLOATS, dimension.getAttribute(RIVERBEDS).size());
        onScreen(() -> dimension.setAttribute(HANDLES, new ArrayList<>(List.of(40f, 60f, 70f, 8f, 140f, 60f, 70f, 8f)),
                false));
        assertEquals(List.of(Riverbed.DEFAULT, Riverbed.DEFAULT), beds());
    }

    @Test
    void everyNodeCountGetsItsBedsOntoTheCurve() {
        for (int count = 1; count <= 6; count++) {
            var nodes = new ArrayList<Point4f>();
            for (int i = 0; i < count; i++)
                nodes.add(new PathNode(40 + 60 * i, 60 + 10 * (i % 2), 70, 8,
                        new Riverbed(ROUND, new RiverDepth(i + 2, true))));
            var curve = PathToolBackend.getPathFromNodes(nodes, 1).path;
            for (var node : nodes)
                assertEquals(PathNode.riverbedOf(node),
                        PathNode.riverbedOf(curve.stream()
                                .filter(point -> point.x == node.x && point.y == node.y)
                                .findFirst()
                                .orElseThrow()),
                        count + " nodes");
            assertTrue(curve.stream().allMatch(point -> point.w == 8), count + " nodes: the radius they all have");
        }
    }

    @Test
    void applyAsRiverCarvesEveryNodesBedAndBlendsBetweenThem() throws Exception {
        // flat and four deep, then twelve deep; the last node is wider
        var flat = new RiverbedShape(new Handle(0, 1), new Handle(0, 1));
        setBeds(new Riverbed(flat, new RiverDepth(4, true)), new Riverbed(flat, new RiverDepth(12, true)),
                new Riverbed(flat, new RiverDepth(0.25f, false)));
        onScreen(() -> {
            tool.openPathSettings("Apply as river", PathTool.SettingsKind.RIVER);
            tool.applyButton().doClick();
            tool.closePathSettings();
        });
        assertEquals(70 - 4, dimension.getIntHeightAt(40, 60));
        assertEquals(70 - 8, dimension.getIntHeightAt(90, 60), "halfway");
        assertEquals(70 - 12, dimension.getIntHeightAt(140, 60));
        assertEquals(70 - 8, dimension.getIntHeightAt(240, 60), "a quarter of 32");
        assertEquals(70, dimension.getWaterLevelAt(140, 60));
        // across the river: what its view shows, in blocks and in fractions
        var bed = beds().get(1);
        for (int distance = 0; distance <= 7; distance++) {
            assertEquals(70 - bed.blocksAt(8, distance), dimension.getIntHeightAt(140, 60 + distance),
                    "distance " + distance);
            assertEquals(70 - bed.depthAt(8, distance), dimension.getHeightAt(140, 60 + distance), 1 / 256d,
                    "distance " + distance);
        }
    }

    @Test
    void depthsBetweenTwoBlocksAreCarvedLikeTheViewShowsThem() throws Exception {
        // V of 15 wide: every depth beside the middle ends on a half
        onScreen(() -> dimension.setAttribute(HANDLES,
                new ArrayList<>(List.of(40f, 60f, 70f, 7.5f, 140f, 60f, 70f, 7.5f)), false));
        onScreen(() -> {
            tool.openPathSettings("Apply as river", PathTool.SettingsKind.RIVER);
            tool.applyButton().doClick();
            tool.closePathSettings();
        });
        for (int distance = 0; distance <= 7; distance++)
            assertEquals(70 - Riverbed.DEFAULT.blocksAt(7.5f, distance), dimension.getIntHeightAt(90, 60 + distance),
                    "distance " + distance);
    }

    @Test
    void theRiverIsAsWideAsSetAtEveryHeight() throws Exception {
        // as flat at the bank as it gets, on a path running down through all
        // fractions of a block
        onScreen(() -> dimension.setAttribute(HANDLES,
                new ArrayList<>(List.of(40f, 60f, 74f, 8f, 140f, 60f, 70.3f, 8f, 240f, 60f, 66.5f, 8f)), false));
        var bed = new Riverbed(new RiverbedShape(new Handle(0.6f, 0), new Handle(0.6f, 1)), new RiverDepth(5, true));
        setBeds(bed, bed, bed);
        onScreen(() -> {
            tool.openPathSettings("Apply as river", PathTool.SettingsKind.RIVER);
            uncheck(tool.pathSettingsPanel(), "Snap to terrain");
            tool.applyButton().doClick();
            tool.closePathSettings();
        });
        for (int x = 45; x <= 235; x++)
            for (int distance = -8; distance <= 8; distance++) {
                int water = dimension.getWaterLevelAt(x, 60 + distance);
                assertEquals(water - bed.blocksAt(8, Math.abs(distance)), dimension.getIntHeightAt(x, 60 + distance),
                        x + ", distance " + distance);
            }
        assertEquals(70, dimension.getWaterLevelAt(140, 60));
        assertEquals(74, dimension.getWaterLevelAt(45, 60));
    }

    @Test
    void theDialogsCrossSectionIsTheMiddleNodes() throws Exception {
        var bed = new Riverbed(ROUND, new RiverDepth(5, true));
        var other = new Riverbed(RiverbedShape.DEFAULT, new RiverDepth(12, true));
        // the first of the two middle ones; the others differ in everything
        onScreen(() -> dimension.setAttribute(HANDLES,
                new ArrayList<>(
                        List.of(40f, 60f, 90f, 20f, 100f, 60f, 74f, 6f, 160f, 60f, 66f, 16f, 220f, 60f, 64f, 16f)),
                false));
        setBeds(other, bed, other, other);
        onScreen(() -> {
            tool.openPathSettings("Apply as river", PathTool.SettingsKind.RIVER);
            var columns = tool.crossSectionView().getColumns();
            assertEquals(12, columns.stream().filter(CrossSectionView.Column::hasWater).count(), "its width");
            int middle = columns.size() / 2;
            for (int i = 0; i < 6; i++) {
                var column = columns.get(middle + i);
                assertEquals(74, column.waterHeight());
                assertEquals(74 - bed.blocksAt(6, i + 0.5f), column.terrainHeight(), "column " + i);
            }
            tool.closePathSettings();
        });
    }

    private static void uncheck(Container container, String text) {
        for (Component child : container.getComponents())
            if (child instanceof javax.swing.JCheckBox box && text.equals(box.getText())) {
                if (box.isSelected())
                    box.doClick();
            } else if (child instanceof Container inner)
                uncheck(inner, text);
    }

    private void setBeds(Riverbed... beds) throws Exception {
        onScreen(() -> {
            var data = new ArrayList<Float>();
            for (var bed : beds)
                data.addAll(bed.toFloats());
            dimension.setAttribute(RIVERBEDS, data, false);
        });
        paint();
    }

    private List<Riverbed> beds() {
        return tool.getCurrentPath().stream().map(PathNode::riverbedOf).toList();
    }

    private static Riverbed bed(List<Point4f> path, int node) {
        return PathNode.riverbedOf(path.get(node));
    }

    private void select(int... nodes) throws Exception {
        onScreen(() -> {
            click(new Point(300, 5), 0);
            int modifiers = 0;
            for (int node : nodes) {
                var at = tool.getCurrentPath().get(node);
                click(new Point((int) at.x, (int) at.y), modifiers);
                modifiers = InputEvent.CTRL_DOWN_MASK;
            }
            assertEquals(nodes.length, tool.selectedNodes().size());
            tool.setEditMode(EditMode.RIVERBED);
        });
        paint();
    }

    private void click(Point world, int modifiers) {
        Point at = view.worldToView(world);
        view.dispatchEvent(new MouseEvent(view, MouseEvent.MOUSE_PRESSED, 0, modifiers | InputEvent.BUTTON1_DOWN_MASK,
                at.x, at.y, 1, false, MouseEvent.BUTTON1));
        view.dispatchEvent(new MouseEvent(view, MouseEvent.MOUSE_RELEASED, 0, modifiers, at.x, at.y, 1, false,
                MouseEvent.BUTTON1));
    }

    private void mouse(int id, Point at) {
        editor().dispatchEvent(new MouseEvent(editor(), id, 0,
                id == MouseEvent.MOUSE_RELEASED ? 0 : InputEvent.BUTTON1_DOWN_MASK, at.x, at.y, 1, false,
                id == MouseEvent.MOUSE_DRAGGED ? MouseEvent.NOBUTTON : MouseEvent.BUTTON1));
    }

    /** Paints the overlay, and lets what it queued for after painting run. */
    private void paint() throws Exception {
        onScreen(() -> {
            for (var component : view.getComponents())
                if (component instanceof MapToolOverlay overlay) {
                    overlay.setSize(900, 620);
                    overlay.paint(new BufferedImage(900, 620, BufferedImage.TYPE_INT_ARGB).createGraphics());
                }
        });
        // without a window nothing lays itself out
        onScreen(() -> layOut((Container) find("PathTool.Riverbed")));
    }

    private static void layOut(Container container) {
        container.doLayout();
        for (Component child : container.getComponents())
            if (child instanceof Container inner)
                layOut(inner);
    }

    private RiverbedEditor editor() {
        return (RiverbedEditor) find("PathTool.RiverbedEditor");
    }

    private Component find(String name) {
        return find(view, name);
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

    private interface Step
    {
        void run() throws Exception;
    }

    private static void onScreen(Step step) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                step.run();
            } catch (Exception exception) {
                throw new RuntimeException(exception);
            }
        });
    }
}

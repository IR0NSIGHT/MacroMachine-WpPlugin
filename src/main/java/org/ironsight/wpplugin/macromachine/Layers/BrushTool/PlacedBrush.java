package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import static org.ironsight.wpplugin.macromachine.i18n.Texts.tr;

import java.awt.Point;
import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import org.ironsight.wpplugin.macromachine.Gui.PreciseDrag;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.TransformBoxEditor;

/**
 * A brush placed on the map as a node, instead of painting with it: moved,
 * turned and scaled with the transform box of the Path and City Tools. The
 * brush gives it its shape, and its radius and rotation when it is placed.
 * Angles are in degrees, counter-clockwise on the map.
 */
public final class PlacedBrush
{
    /**
     * @param centre
     *            on the map, in blocks
     * @param radius
     *            the brush's when it was placed
     * @param scaleX
     *            times {@code radius}; negative is mirrored
     * @param degrees
     *            how far the brush is turned
     */
    record Node(Point2D.Double centre, int radius, double scaleX, double scaleY, double degrees) {
    }

    /**
     * @param brushRadius
     *            the brush's when the node was applied, as {@code brushDegrees}
     * @param anchor
     *            blocks from the node; null while it is at the node
     */
    private record Applied(Node node, int brushRadius, double brushDegrees, Point anchor) {
    }

    /**
     * What the node's handles change; a click on the node goes to the next one, as
     * in the Path Tool.
     */
    enum Editor {
        TRANSFORM(tr("brush.editor.transform"), tr("brush.editor.transform"), "scaling"), STRENGTH(
                tr("brush.editor.strength"), tr("brush.editor.strengthTitle"), "arrow-up-from-line");

        /** The short title is for the toolbar. */
        final String shortTitle, title, icon;

        Editor(String shortTitle, String title, String icon) {
            this.shortTitle = shortTitle;
            this.title = title;
            this.icon = icon;
        }
    }

    /**
     * Pixels the mouse moves before a press becomes a drag, as in the other tools.
     */
    private static final int DRAG_DISTANCE = 3;

    private final TransformBoxEditor editor = new TransformBoxEditor();
    private final PreciseDrag cursor = new PreciseDrag();
    /** Stays for the next node. */
    private Editor selected = Editor.TRANSFORM;
    private Node node;
    /** What was applied last, which the next node repeats; null for none. */
    private Applied last;
    /**
     * The strength when the drag of its gauge began; null while none is dragged.
     */
    private Double gaugeStart;
    private double gaugeScale;
    private boolean onNode;
    private Point pressed;
    private boolean dragged;
    private String header;

    public boolean isPlaced() {
        return node != null;
    }

    /**
     * Places {@link #next}; it keeps its radius and rotation when the brush's
     * change.
     */
    public void place(int blockX, int blockY, int brushRadius, double brushDegrees) {
        editor.cancel();
        editor.resetPivot();
        node = next(blockX, blockY, brushRadius, brushDegrees);
        if (last != null && last.anchor != null)
            editor.placePivot(this, new Point2D.Double(blockX + last.anchor.x, blockY + last.anchor.y));
    }

    /**
     * The node a click on a block places: as the brush, or as the one applied last,
     * turned and resized by as much as the brush has been since.
     */
    Node next(int blockX, int blockY, int brushRadius, double brushDegrees) {
        var centre = new Point2D.Double(blockX + 0.5, blockY + 0.5);
        if (last == null)
            return new Node(centre, brushRadius, 1, 1, brushDegrees);
        double resized = (brushRadius + 0.5) / (last.brushRadius + 0.5);
        return new Node(centre, last.node.radius, last.node.scaleX * resized, last.node.scaleY * resized,
                last.node.degrees + brushDegrees - last.brushDegrees);
    }

    /** The node is applied: the next one repeats it. */
    void remember(int brushRadius, double brushDegrees) {
        Point anchor = anchor();
        if (anchor != null)
            anchor.translate(-(int) Math.floor(node.centre.x), -(int) Math.floor(node.centre.y));
        last = new Applied(node, brushRadius, brushDegrees, anchor);
    }

    /** The next node is as the brush again. */
    void forget() {
        last = null;
    }

    /** Whether the next node is as the one applied last. */
    public boolean repeats() {
        return last != null;
    }

    public void remove() {
        cancelDrag();
        node = null;
    }

    /** The node as the running drag shows it. */
    Node shown() {
        AffineTransform drag = editor.worldTransform(node.degrees);
        if (drag == null)
            return node;
        var centre = new Point2D.Double();
        drag.transform(node.centre, centre);
        return switch (editor.op()) {
            case ROTATE -> new Node(centre, node.radius, node.scaleX, node.scaleY, node.degrees + editor.degrees());
            case SCALE -> new Node(centre, node.radius, node.scaleX * editor.scaleX(), node.scaleY * editor.scaleY(),
                    node.degrees);
            default -> new Node(centre, node.radius, node.scaleX, node.scaleY, node.degrees);
        };
    }

    /**
     * From the brush's square, -1 to 1 in both directions and upright, to the map.
     */
    public AffineTransform toWorld() {
        Node shown = shown();
        var transform = AffineTransform.getTranslateInstance(shown.centre.x, shown.centre.y);
        transform.rotate(-Math.toRadians(shown.degrees));
        transform.scale((shown.radius + 0.5) * shown.scaleX, (shown.radius + 0.5) * shown.scaleY);
        return transform;
    }

    /**
     * The block the user put the anchor on, as the running drag shows it; null
     * while it is at the node. As the Path Tool's pivot it travels with a move and
     * stays put otherwise.
     */
    Point anchor() {
        Point2D.Double at;
        if (editor.kind() == TransformBoxEditor.Handle.PIVOT && dragged)
            at = editor.displayedPivot(this, null);
        else if (editor.customPivot(this))
            at = editor.pivot(this, null);
        else
            return null;
        boolean moves = editor.op() == TransformBoxEditor.Handle.MOVE;
        return new Point((int) at.x + (moves ? editor.moveX() : 0), (int) at.y + (moves ? editor.moveY() : 0));
    }

    /** The block whose ground the brush rises from: the anchor's, or the node's. */
    public Point foot() {
        Point anchor = anchor();
        if (anchor != null)
            return anchor;
        Point2D.Double centre = shown().centre;
        return new Point((int) Math.floor(centre.x), (int) Math.floor(centre.y));
    }

    Editor editor() {
        return selected;
    }

    void select(Editor editor) {
        selected = editor;
    }

    // ---- dragging ----

    /**
     * The node itself is pressed: dragging moves it, a click goes to the next
     * editor.
     */
    void startOnNode(Point view, Point2D.Double world) {
        startDrag(new TransformBoxEditor.Hit(TransformBoxEditor.Handle.MOVE, 0), view, world);
        onNode = true;
    }

    /** The strength's handle is pressed. */
    void startGauge(Point view, double value, double pixelsPerBlock) {
        cancelDrag();
        pressed = new Point(view);
        dragged = false;
        cursor.start(view);
        gaugeStart = value;
        gaugeScale = pixelsPerBlock;
    }

    boolean gauging() {
        return gaugeStart != null;
    }

    double gaugeStart() {
        return gaugeStart;
    }

    /**
     * Pixels per block of the dragged gauge: they stay the same during the drag.
     */
    double gaugeScale() {
        return gaugeScale;
    }

    /** The strength for the mouse, in whole blocks. */
    double gauged(Point2D.Double cursor) {
        return dragged ? Math.round(gaugeStart + (pressed.y - cursor.y) / gaugeScale) : gaugeStart;
    }

    /**
     * The anchor's handle is pressed.
     *
     * @param block
     *            where the handle is shown
     */
    void startAnchor(Point view, Point2D.Double world, Point block) {
        startDrag(new TransformBoxEditor.Hit(TransformBoxEditor.Handle.PIVOT, 0), view, world);
        editor.start(new TransformBoxEditor.Hit(TransformBoxEditor.Handle.PIVOT, 0),
                new Point2D.Double(block.x, block.y), world, false);
    }

    void startDrag(TransformBoxEditor.Hit handle, Point view, Point2D.Double world) {
        cancelDrag();
        pressed = new Point(view);
        dragged = false;
        cursor.start(view);
        editor.start(handle, node.centre, world, false);
    }

    boolean dragging() {
        return pressed != null;
    }

    TransformBoxEditor.Handle draggedHandle() {
        return editor.kind();
    }

    /** The mouse in view coordinates, slowed down while {@code precise}. */
    Point2D.Double cursor(Point view, boolean precise) {
        dragged |= pressed.distanceSq(view) >= DRAG_DISTANCE * DRAG_DISTANCE;
        return cursor.update(view, precise);
    }

    void drag(Point2D.Double world) {
        if (!dragged)
            return;
        var readout = editor.update(world, node.degrees, value -> value);
        header = readout == null ? null : readout.label() + ": " + readout.value();
    }

    /** What the end of a drag did. */
    enum Released {
        NEXT_EDITOR, ANCHOR_RESET, OTHER
    }

    /**
     * A click on the node selects the next editor, a double click on the anchor
     * puts it back at the node.
     */
    Released finishDrag() {
        boolean clicked = onNode && !dragged;
        node = shown();
        boolean reset = !gauging() && editor.finish(this, dragged, dragged);
        cancelDrag();
        if (clicked)
            selected = Editor.values()[(selected.ordinal() + 1) % Editor.values().length];
        return clicked ? Released.NEXT_EDITOR : reset ? Released.ANCHOR_RESET : Released.OTHER;
    }

    void cancelDrag() {
        editor.cancel();
        pressed = null;
        gaugeStart = null;
        onNode = false;
        header = null;
    }

    /** What the running drag does, as "Rotate: 30°", or null. */
    String header() {
        return header;
    }

    /**
     * @param anchor
     *            its handle in view coordinates; null for none
     */
    TransformBoxEditor.Hit handleAt(Point view, TransformBoxEditor.ShownBox box, Point2D anchor, double reach) {
        return editor.hitTest(view, box, false, true, anchor, reach * reach);
    }
}

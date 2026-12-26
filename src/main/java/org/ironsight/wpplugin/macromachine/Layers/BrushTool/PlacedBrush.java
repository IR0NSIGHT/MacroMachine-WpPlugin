package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import java.awt.Point;
import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import org.ironsight.wpplugin.macromachine.Gui.PreciseDrag;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.TransformBoxEditor;

/**
 * A brush placed on the map as a node, instead of painting with it: moved,
 * turned, scaled and mirrored with the transform box of the Path and City
 * Tools. The node keeps its change to WorldPainter's brush, so the brush's
 * radius and rotation still work on it. Angles are in degrees,
 * counter-clockwise on the map.
 */
public final class PlacedBrush
{
    /**
     * @param centre
     *            on the map, in blocks
     * @param scaleX
     *            times the brush's radius; negative is mirrored
     * @param degrees
     *            added to the brush's own rotation
     */
    record Node(Point2D.Double centre, double scaleX, double scaleY, double degrees) {
    }

    /**
     * Pixels the mouse moves before a press becomes a drag, as in the other tools.
     */
    private static final int DRAG_DISTANCE = 3;

    private final TransformBoxEditor editor = new TransformBoxEditor();
    private final PreciseDrag cursor = new PreciseDrag();
    private Node node;
    private Point pressed;
    private boolean dragged;
    private String header;

    public boolean isPlaced() {
        return node != null;
    }

    /** In the middle of a block, as large and turned as the brush. */
    public void place(int blockX, int blockY) {
        editor.cancel();
        node = new Node(new Point2D.Double(blockX + 0.5, blockY + 0.5), 1, 1, 0);
    }

    public void remove() {
        cancelDrag();
        node = null;
    }

    /** Left and right swap, along the box. */
    public void mirror() {
        node = new Node(node.centre, -node.scaleX, node.scaleY, node.degrees);
    }

    /** The node as the running drag shows it. */
    Node shown(double ownDegrees) {
        AffineTransform drag = editor.worldTransform(ownDegrees + node.degrees);
        if (drag == null)
            return node;
        var centre = new Point2D.Double();
        drag.transform(node.centre, centre);
        return switch (editor.op()) {
            case ROTATE -> new Node(centre, node.scaleX, node.scaleY, node.degrees + editor.degrees());
            case SCALE -> new Node(centre, node.scaleX * editor.scaleX(), node.scaleY * editor.scaleY(), node.degrees);
            default -> new Node(centre, node.scaleX, node.scaleY, node.degrees);
        };
    }

    /**
     * From the brush's square, -1 to 1 in both directions and upright, to the map.
     *
     * @param radius
     *            the brush's, in blocks
     * @param ownDegrees
     *            the brush's own rotation
     */
    public AffineTransform toWorld(double radius, double ownDegrees) {
        Node shown = shown(ownDegrees);
        var transform = AffineTransform.getTranslateInstance(shown.centre.x, shown.centre.y);
        transform.rotate(-Math.toRadians(ownDegrees + shown.degrees));
        transform.scale((radius + 0.5) * shown.scaleX, (radius + 0.5) * shown.scaleY);
        return transform;
    }

    // ---- dragging ----

    void startDrag(TransformBoxEditor.Hit handle, Point view, Point2D.Double world) {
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

    void drag(Point2D.Double world, double ownDegrees) {
        if (!dragged)
            return;
        var readout = editor.update(world, ownDegrees + node.degrees, value -> value);
        header = readout == null ? null : readout.label() + ": " + readout.value();
    }

    void finishDrag(double ownDegrees) {
        node = shown(ownDegrees);
        cancelDrag();
    }

    void cancelDrag() {
        editor.cancel();
        pressed = null;
        header = null;
    }

    /** What the running drag does, as "Rotate: 30°", or null. */
    String header() {
        return header;
    }

    TransformBoxEditor.Hit handleAt(Point view, TransformBoxEditor.ShownBox box, double reach) {
        return editor.hitTest(view, box, false, true, null, reach * reach);
    }
}

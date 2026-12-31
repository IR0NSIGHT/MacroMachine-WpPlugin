package org.ironsight.wpplugin.macromachine.Layers.PathBuilder;

import java.util.Objects;
import javax.vecmath.Point4f;
import javax.vecmath.Tuple4f;

/**
 * A node of the path or a point of its curve: position (x, y), height (z) and
 * radius (w) of the plain point, and the riverbed there. A node without one
 * ({@code null}, like every plain point) gets it from the nodes around it; the
 * curve's points always have one.
 */
final class PathNode extends Point4f
{
    Riverbed riverbed;

    PathNode(float x, float y, float height, float radius, Riverbed riverbed) {
        super(x, y, height, radius);
        this.riverbed = riverbed;
    }

    /** A copy that keeps the riverbed (the plain point's constructor drops it). */
    static PathNode copyOf(Point4f point) {
        return new PathNode(point.x, point.y, point.z, point.w, riverbedOf(point));
    }

    static Riverbed riverbedOf(Tuple4f point) {
        return point instanceof PathNode node ? node.riverbed : null;
    }

    // vecmath has both: which one is called depends on the static type
    @Override
    public boolean equals(Tuple4f other) {
        return super.equals(other) && Objects.equals(riverbed, riverbedOf(other));
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Tuple4f tuple && equals(tuple);
    }

    @Override
    public int hashCode() {
        return super.hashCode();
    }
}

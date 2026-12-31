package org.ironsight.wpplugin.macromachine.Layers.PathBuilder;

import java.util.Collections;
import java.util.List;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.RiverbedShape.Handle;

/** A river's bed: its form, and how deep that form is carved. */
public record Riverbed(RiverbedShape shape, RiverDepth depth) {
    /** The bed of a river none of whose nodes has one. */
    public static final Riverbed DEFAULT = new Riverbed(RiverbedShape.DEFAULT, RiverDepth.DEFAULT);
    /** Numbers {@link #toFloats} saves per riverbed. */
    static final int FLOATS = 6;

    /**
     * Blocks the bed lies below the water at the bank, and nowhere less: just
     * enough for a block of water, so the river is as wide as it is set.
     */
    static final double SHORE = 0.5;
    /** The finest step of WorldPainter's heights. */
    private static final double HEIGHT_STEP = 1 / 256d;

    /**
     * How far the bed lies below the water's top block, {@code distance} blocks
     * from the middle of a river with this radius. Never exactly between two
     * blocks: there, rounding errors (or rounding the terrain's height instead of
     * the depth) would decide which one it is.
     */
    double depthAt(float radius, float distance) {
        double exact = blocksFor(shape.depthAt(((double) radius - distance) / radius), 2 * radius);
        double between = Math.floor(exact) + 0.5;
        return Math.abs(exact - between) < HEIGHT_STEP ? between + HEIGHT_STEP : exact;
    }

    /** The depth in blocks a depth of the form stands for: 0 is the shore's. */
    double blocksFor(double share, float width) {
        return SHORE + share * (depth.blocks(width) - SHORE);
    }

    /** The form's depth for a depth in blocks. */
    double shareFor(double blocks, float width) {
        return (blocks - SHORE) / (depth.blocks(width) - SHORE);
    }

    /** {@link #depthAt} in whole blocks of water; at least one. */
    public int blocksAt(float radius, float distance) {
        return (int) Math.round(depthAt(radius, distance));
    }

    /**
     * The bed on the way from one node ({@code t} 0) to the next (1), where the
     * river is {@code width} blocks wide.
     */
    static Riverbed between(Riverbed a, Riverbed b, float t, float width) {
        if (a.equals(b))
            return a;
        boolean absolute = a.depth.absoluteDepth();
        // blocks and a relation have only the depth in blocks in common
        var depth = absolute == b.depth.absoluteDepth()
                ? new RiverDepth(mix(a.depth.depth(), b.depth.depth(), t), absolute)
                : new RiverDepth(mix(a.depth.blocks(width), b.depth.blocks(width), t), true);
        return new Riverbed(new RiverbedShape(mix(a.shape.bankHandle(), b.shape.bankHandle(), t),
                mix(a.shape.middleHandle(), b.shape.middleHandle(), t)), depth);
    }

    private static Handle mix(Handle a, Handle b, float t) {
        return new Handle(mix(a.position(), b.position(), t), mix(a.depth(), b.depth(), t));
    }

    private static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** To save a node's; {@code null}, a node without one, has depth 0. */
    static List<Float> toFloats(Riverbed riverbed) {
        if (riverbed == null)
            return Collections.nCopies(FLOATS, 0f);
        var shape = riverbed.shape;
        var depth = riverbed.depth;
        return List.of(shape.bankHandle().position(), shape.bankHandle().depth(), shape.middleHandle().position(),
                shape.middleHandle().depth(), depth.depth(), depth.absoluteDepth() ? 1f : 0f);
    }

    static Riverbed fromFloats(List<Float> data) {
        return data.get(4) == 0
                ? null
                : new Riverbed(
                        new RiverbedShape(new Handle(data.get(0), data.get(1)), new Handle(data.get(2), data.get(3))),
                        new RiverDepth(data.get(4), data.get(5) != 0));
    }
}

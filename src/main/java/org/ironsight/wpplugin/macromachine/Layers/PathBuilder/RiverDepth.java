package org.ironsight.wpplugin.macromachine.Layers.PathBuilder;

/**
 * How deep a river is in its middle. {@code absoluteDepth}: {@code depth}
 * blocks everywhere. Otherwise {@code depth} is a share of the river's width at
 * each node of the path: a river three times as wide as deep has 1/3.
 */
public record RiverDepth(float depth, boolean absoluteDepth) {
    static final float MAX_BLOCKS = 64;
    /** Three times as wide as deep. */
    public static final RiverDepth DEFAULT = new RiverDepth(1 / 3f, false);

    public RiverDepth {
        if (!(depth > 0))
            throw new IllegalArgumentException("A river is deeper than 0: " + depth);
    }

    /**
     * The whole blocks, or the share of the width (more than 1 for a river deeper
     * than wide), that come to this depth.
     */
    static RiverDepth ofBlocks(float blocks, boolean absoluteDepth, float width) {
        float limited = Math.max(1, Math.min(MAX_BLOCKS, blocks));
        return new RiverDepth(absoluteDepth ? Math.round(limited) : limited / width, absoluteDepth);
    }

    /** In blocks where the river is {@code width} blocks wide; at least one. */
    public float blocks(float width) {
        return Math.max(1, absoluteDepth ? depth : depth * width);
    }
}

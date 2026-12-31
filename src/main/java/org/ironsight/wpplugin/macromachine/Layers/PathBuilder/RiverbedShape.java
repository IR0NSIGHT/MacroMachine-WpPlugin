package org.ironsight.wpplugin.macromachine.Layers.PathBuilder;

/**
 * The form of a river's bed from the bank to the middle, the same on both
 * sides: a cubic Bézier curve with one handle at each end. All depths are
 * shares of the way from the depth at the bank down to the one in the middle,
 * so the form is the same however deep or wide the river is.
 */
public record RiverbedShape(Handle bankHandle, Handle middleHandle) {
    /**
     * {@code position}: 0 at the bank, 1 in the middle of the river; between them,
     * so the bed has one depth everywhere. {@code depth}: 0 as at the bank, 1 as in
     * the middle.
     */
    public record Handle(float position, float depth) {
        public Handle {
            position = Math.max(0, Math.min(1, position));
            depth = Math.max(0, Math.min(MAX_DEPTH, depth));
        }
    }

    static final float MAX_DEPTH = 2;

    /** Straight from the bank down to the middle. */
    public static final RiverbedShape DEFAULT = new RiverbedShape(new Handle(1 / 3f, 1 / 3f),
            new Handle(2 / 3f, 2 / 3f));

    RiverbedShape withBankHandle(Handle handle) {
        return new RiverbedShape(handle, middleHandle);
    }

    RiverbedShape withMiddleHandle(Handle handle) {
        return new RiverbedShape(bankHandle, handle);
    }

    /** Depth of the bed at a position (0 bank, 1 middle). */
    double depthAt(double position) {
        if (position <= 0)
            return 0;
        if (position >= 1)
            return 1;
        // the handles lie between bank and middle, so the position only grows along
        // the curve and bisection finds its one point there
        double low = 0, high = 1;
        for (int i = 0; i < 44; i++) {
            double t = (low + high) / 2;
            if (bezier(t, bankHandle.position(), middleHandle.position()) < position)
                low = t;
            else
                high = t;
        }
        return bezier((low + high) / 2, bankHandle.depth(), middleHandle.depth());
    }

    /** From 0 to 1. */
    private static double bezier(double t, double first, double second) {
        double u = 1 - t;
        return 3 * u * u * t * first + 3 * u * t * t * second + t * t * t;
    }
}

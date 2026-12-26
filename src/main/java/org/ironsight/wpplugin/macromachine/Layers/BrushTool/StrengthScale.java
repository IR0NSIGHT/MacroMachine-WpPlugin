package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

/**
 * Where a strength is on its gauge: about linear near 0 and logarithmic further
 * out, so that single blocks and {@value #MAX} of them fit the same length.
 */
public final class StrengthScale
{
    /** Greatest strength in blocks, up and down. */
    public static final int MAX = 2000;
    /** Length of the gauge in pixels, up and down. */
    static final int LENGTH = 260;
    /** Blocks up to which the scale is about linear. */
    private static final double LINEAR = 20;
    private static final double PIXELS = LENGTH / asinh(MAX / LINEAR);

    private StrengthScale() {
    }

    static double pixels(double blocks) {
        return PIXELS * asinh(blocks / LINEAR);
    }

    static double blocks(double pixels) {
        return LINEAR * Math.sinh(pixels / PIXELS);
    }

    /** About as exact as a pixel of the gauge is there. */
    static double rounded(double blocks) {
        double size = Math.abs(blocks);
        int step = size < 100 ? 1 : size < 500 ? 5 : size < 1000 ? 10 : 50;
        return Math.round(blocks / step) * (double) step;
    }

    private static double asinh(double value) {
        double size = Math.abs(value);
        return Math.signum(value) * Math.log(size + Math.sqrt(size * size + 1));
    }
}

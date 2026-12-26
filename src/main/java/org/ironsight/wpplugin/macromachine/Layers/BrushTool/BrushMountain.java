package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;

/**
 * Draws the strengths of a brush as a mountain, seen from the south and lit
 * from the north-west, with a contour line every {@value #CONTOUR} blocks.
 */
final class BrushMountain
{
    private static final int CONTOUR = 10;

    /** Pixels are drawn this much finer in both directions, for smooth edges. */
    private static final int FINER = 2;
    private static final double PITCH = Math.toRadians(40), SIN = Math.sin(PITCH), COS = Math.cos(PITCH);
    /** Towards the light: right, towards the viewer, up. */
    private static final double LIGHT_X = -0.62, LIGHT_Z = 0.25, LIGHT_UP = 0.74;
    private static final int SURFACE = 0xD5CEE6, LINE = 0x2A2438;
    /**
     * The viewer stands this far round the corner, so square brushes show two
     * sides.
     */
    private static final int TURN = 25;

    private final char[] strengths;
    private final int size, peak;
    private final double cos, sin;

    private BrushMountain(char[] strengths, int size, int degrees, int peak) {
        this.strengths = strengths;
        this.size = size;
        this.peak = peak;
        cos = Math.cos(Math.toRadians(degrees + TURN));
        sin = Math.sin(Math.toRadians(degrees + TURN));
    }

    /**
     * @param strengths
     *            {@code size * size} strengths, 0 to 65535 for full strength
     * @param width
     *            of the square image, in pixels
     * @param degrees
     *            how far the brush is turned
     * @param peak
     *            height of full strength, in blocks; the brush is {@code size}
     *            blocks wide
     */
    static BufferedImage render(char[] strengths, int size, int width, int degrees, int peak) {
        return new BrushMountain(strengths, size, degrees, peak).render(width);
    }

    /** Height in blocks; negative beside the brush. */
    private double height(double x, double z) {
        double column = cos * x + sin * z + (size - 1) / 2.0, row = cos * z - sin * x + (size - 1) / 2.0;
        if (column < 0 || row < 0 || column >= size - 1 || row >= size - 1)
            return -1;
        int left = (int) column, top = (int) row, at = top * size + left;
        double right = column - left, below = row - top;
        double strength = (strengths[at] * (1 - right) + strengths[at + 1] * right) * (1 - below)
                + (strengths[at + size] * (1 - right) + strengths[at + size + 1] * right) * below;
        return strength * peak / 65535;
    }

    private BufferedImage render(int width) {
        // what the mountain covers, seen from the viewer, in blocks
        double side = size / 2.0, top = 0, bottom = 0;
        for (int row = 0; row < size; row++)
            for (int column = 0; column < size; column++) {
                int strength = strengths[row * size + column];
                if (strength == 0)
                    continue;
                int right = column - size / 2, down = row - size / 2;
                double foot = (sin * right + cos * down) * SIN;
                side = Math.max(side, Math.abs(cos * right - sin * down) + 1);
                top = Math.min(top, foot - strength * COS * peak / 65535);
                bottom = Math.max(bottom, foot);
            }
        // the brush's width fills the image, unless corners or the peak need more
        double extent = Math.max(2 * side, bottom - top + 4);
        int n = width * FINER;
        double block = extent / n; // blocks per fine pixel
        double middle = n / 2.0 - (top + bottom) / 2 / block;
        var heights = new float[n * n];
        var light = new float[n * n];
        Arrays.fill(heights, -1);
        for (int column = 0; column < n; column++) {
            double x = (column + 0.5) * block - extent / 2;
            int horizon = n; // rows from here down are drawn
            double nearHeight = 0, nearRow = n;
            for (double z = size * 0.75; z >= -size * 0.75; z -= block) {
                double height = height(x, z);
                double row = middle + (z * SIN - Math.max(height, 0) * COS) / block;
                int first = Math.max((int) Math.ceil(row), 0);
                if (first < horizon && Math.max(height, nearHeight) > 0) {
                    float lit = light(x, z);
                    for (int y = horizon - 1; y >= first; y--) {
                        double part = nearRow - row < 1e-6 ? 1 : Math.clamp((nearRow - y) / (nearRow - row), 0, 1);
                        heights[y * n + column] = (float) (nearHeight + part * (height - nearHeight));
                        light[y * n + column] = lit;
                    }
                }
                horizon = Math.min(horizon, first);
                nearHeight = Math.max(height, 0);
                nearRow = row;
            }
        }
        return image(width, n, heights, light);
    }

    private float light(double x, double z) {
        double reach = 1.5;
        double slopeX = (Math.max(height(x + reach, z), 0) - Math.max(height(x - reach, z), 0)) / (2 * reach);
        double slopeZ = (Math.max(height(x, z + reach), 0) - Math.max(height(x, z - reach), 0)) / (2 * reach);
        double facing = (LIGHT_UP - slopeX * LIGHT_X - slopeZ * LIGHT_Z)
                / Math.sqrt(1 + slopeX * slopeX + slopeZ * slopeZ);
        return (float) (0.3 + 0.7 * Math.clamp(facing, 0, 1));
    }

    private BufferedImage image(int width, int n, float[] heights, float[] light) {
        var image = new BufferedImage(width, width, BufferedImage.TYPE_INT_ARGB);
        int[] pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        for (int y = 0; y < width; y++)
            for (int x = 0; x < width; x++) {
                float red = 0, green = 0, blue = 0;
                int drawn = 0;
                for (int fine = 0; fine < FINER * FINER; fine++) {
                    int column = x * FINER + fine % FINER, row = y * FINER + fine / FINER, at = row * n + column;
                    if (heights[at] < 0)
                        continue;
                    int colour = onLine(heights, n, column, row) ? LINE : SURFACE;
                    float lit = colour == SURFACE ? light[at] : 1;
                    red += (colour >> 16 & 0xFF) * lit;
                    green += (colour >> 8 & 0xFF) * lit;
                    blue += (colour & 0xFF) * lit;
                    drawn++;
                }
                if (drawn > 0)
                    pixels[y * width + x] = drawn * 255 / (FINER * FINER) << 24 | Math.round(red / drawn) << 16
                            | Math.round(green / drawn) << 8 | Math.round(blue / drawn);
            }
        return image;
    }

    /**
     * A line is between this pixel and the ones {@code FINER} to the right and
     * below.
     */
    private boolean onLine(float[] heights, int n, int column, int row) {
        int at = row * n + column, step = step(heights[at]);
        return column + FINER < n && differs(step, heights[at + FINER])
                || row + FINER < n && differs(step, heights[at + FINER * n]);
    }

    private boolean differs(int step, float height) {
        return height >= 0 && step(height) != step;
    }

    private int step(float height) {
        return Math.min((int) (height / CONTOUR + 1e-3f), (peak - 1) / CONTOUR); // the peak itself has no line
    }
}

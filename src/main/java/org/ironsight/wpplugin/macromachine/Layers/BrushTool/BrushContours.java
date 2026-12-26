package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import java.awt.Shape;
import java.awt.geom.Path2D;

/**
 * Traces the lines on which a brush has one strength, seen from above. The
 * lines run from -1 to 1 across the brush, which is upright: north is up.
 */
final class BrushContours
{
    /** How far the brush reaches, and its contour lines. */
    record Lines(Shape foot, Shape heights) {
    }

    private final char[] strengths;
    private final int size, radius, step;
    private final double level;
    private final Path2D.Double path = new Path2D.Double();
    /** Where the line crosses the sides of a cell: x, y, x, y... */
    private final double[] crossings = new double[8];
    private int crossed;

    private BrushContours(char[] strengths, int size, double level, int step) {
        this.strengths = strengths;
        this.size = size;
        this.radius = size / 2;
        this.level = level * 65535;
        this.step = step;
    }

    /**
     * @param strengths
     *            {@code size * size} strengths, 0 to 65535 for full strength
     * @param level
     *            the strength to trace, over 0 and up to 1
     * @param step
     *            looks at every {@code step}th strength: fewer, coarser lines
     */
    static Path2D trace(char[] strengths, int size, double level, int step) {
        return new BrushContours(strengths, size, level, step).trace();
    }

    /** Marching squares; around the brush the strength is 0, so all lines close. */
    private Path2D trace() {
        int reach = radius / step + 1;
        for (int row = -reach; row < reach; row++)
            for (int column = -reach; column < reach; column++) {
                double topLeft = strength(column, row), topRight = strength(column + 1, row);
                double bottomLeft = strength(column, row + 1), bottomRight = strength(column + 1, row + 1);
                double left = position(column), right = position(column + 1);
                double top = position(row), bottom = position(row + 1);
                crossed = 0;
                cross(left, top, topLeft, right, top, topRight);
                cross(right, top, topRight, right, bottom, bottomRight);
                cross(right, bottom, bottomRight, left, bottom, bottomLeft);
                cross(left, bottom, bottomLeft, left, top, topLeft);
                for (int i = 0; i < crossed; i += 4) {
                    path.moveTo(crossings[i], crossings[i + 1]);
                    path.lineTo(crossings[i + 2], crossings[i + 3]);
                }
            }
        return path;
    }

    private void cross(double x1, double y1, double from, double x2, double y2, double to) {
        if (from >= level == to >= level)
            return;
        double part = (level - from) / (to - from);
        crossings[crossed++] = x1 + part * (x2 - x1);
        crossings[crossed++] = y1 + part * (y2 - y1);
    }

    private double strength(int column, int row) {
        int x = radius + column * step, y = radius + row * step;
        return x < 0 || y < 0 || x >= size || y >= size ? 0 : strengths[y * size + x];
    }

    /** From -1 to 1; what is beside the brush counts as its edge. */
    private double position(int index) {
        double edge = size / 2.0;
        return Math.clamp(index * step, -edge, edge) / edge;
    }
}

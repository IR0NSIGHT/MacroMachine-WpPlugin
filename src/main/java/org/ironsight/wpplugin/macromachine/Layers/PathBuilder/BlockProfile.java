package org.ironsight.wpplugin.macromachine.Layers.PathBuilder;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Path2D;

/**
 * Draws terrain and water cut open, block by block with square blocks: the
 * height along the path (Path Tool's strip) and across the river
 * ({@link RiverbedEditor}).
 */
final class BlockProfile
{
    static final Color TERRAIN = new Color(136, 110, 84, 235);
    static final Color WATER = new Color(64, 128, 214, 235);
    /** Block outlines appear from this many pixels per block. */
    static final double GRID_MIN_PX = 6;

    private BlockProfile() {
    }

    /**
     * Heights to pixel rows: {@code lowest} at {@code bottom}, {@code range} blocks
     * up to {@code top}. Block {@code h} fills the heights from h to h + 1.
     */
    record HeightAxis(double top, double bottom, double lowest, double range) {
        double yAt(double height) {
            return bottom - (height - lowest) / range * (bottom - top);
        }

        double heightAt(double y) {
            return lowest + (bottom - y) / (bottom - top) * range;
        }

        double pixelsPerBlock() {
            return (bottom - top) / range;
        }
    }

    /** Pixel edges of the visible columns {@code from} to {@code to} (included). */
    record Columns(int from, int to, double[] left, double[] right) {
    }

    /**
     * Terrain and water, one height per column ({@code null}: none; whole blocks or
     * parts of them), filled down to the bottom of the strip; with a block grid
     * when zoomed in far enough.
     */
    static void paintGround(Graphics2D g, Rectangle strip, Number[] terrain, Number[] water, Columns columns,
            HeightAxis axis) {
        // terrain and water as one stepped outline each (not a shape per block)
        double[] left = columns.left(), right = columns.right();
        double floor = strip.y + strip.height;
        var terrainShape = new Path2D.Double();
        var waterShape = new Path2D.Double();
        boolean inTerrain = false, inWater = false;
        for (int k = columns.from(); k <= columns.to(); k++) {
            Number ground = terrain[k];
            if (ground == null) {
                if (inTerrain)
                    closeRun(terrainShape, right[k - 1], floor);
                if (inWater)
                    closeWaterRun(waterShape, terrain, water, k - 1, columns, axis);
                inTerrain = inWater = false;
                continue;
            }
            double groundY = axis.yAt(ground.doubleValue() + 1);
            if (!inTerrain) {
                terrainShape.moveTo(left[k], floor);
                inTerrain = true;
            }
            terrainShape.lineTo(left[k], groundY);
            terrainShape.lineTo(right[k], groundY);
            Number level = water[k];
            if (level != null) {
                double surfaceY = axis.yAt(level.doubleValue() + 1);
                if (!inWater) {
                    waterShape.moveTo(left[k], surfaceY);
                    inWater = true;
                }
                waterShape.lineTo(left[k], surfaceY);
                waterShape.lineTo(right[k], surfaceY);
            } else if (inWater) {
                closeWaterRun(waterShape, terrain, water, k - 1, columns, axis);
                inWater = false;
            }
        }
        if (inTerrain)
            closeRun(terrainShape, right[columns.to()], floor);
        if (inWater)
            closeWaterRun(waterShape, terrain, water, columns.to(), columns, axis);
        g.setColor(TERRAIN);
        g.fill(terrainShape);
        g.setColor(WATER);
        g.fill(waterShape);
        if (axis.pixelsPerBlock() >= GRID_MIN_PX) {
            var solid = new Area(terrainShape);
            solid.add(new Area(waterShape));
            paintGrid(g, strip, solid, columns, axis);
        }
    }

    /**
     * Block grid as lines (one per visible row and column edge), clipped to terrain
     * and water, instead of an outline per block.
     */
    private static void paintGrid(Graphics2D g, Rectangle strip, Shape solid, Columns columns, HeightAxis axis) {
        Shape clipBefore = g.getClip();
        g.clip(solid);
        g.setStroke(new BasicStroke(1f));
        g.setColor(new Color(0, 0, 0, 70));
        for (int block = (int) Math.floor(axis.lowest()); block <= axis.lowest() + axis.range() + 1; block++) {
            int y = (int) Math.round(axis.yAt(block));
            g.drawLine(strip.x, y, strip.x + strip.width, y);
        }
        for (int k = columns.from(); k <= columns.to(); k++) {
            int x = (int) Math.round(columns.left()[k]);
            g.drawLine(x, strip.y, x, strip.y + strip.height);
        }
        g.setClip(clipBefore);
    }

    /**
     * Surface of a height profile block by block: flat across each block's column
     * at the top of its block, with vertical steps between blocks.
     */
    static Path2D steps(int[] blocks, int from, int to, Columns columns, HeightAxis axis) {
        var steps = new Path2D.Double();
        for (int k = from; k <= to; k++) {
            double y = axis.yAt(blocks[k] + 1);
            if (k == from)
                steps.moveTo(columns.left()[k], y);
            else
                steps.lineTo(columns.left()[k], y);
            steps.lineTo(columns.right()[k], y);
        }
        return steps;
    }

    private static void closeRun(Path2D shape, double x, double floor) {
        shape.lineTo(x, floor);
        shape.closePath();
    }

    /** Closes a water run: back along the terrain surface under it. */
    private static void closeWaterRun(Path2D shape, Number[] terrain, Number[] water, int end, Columns columns,
            HeightAxis axis) {
        for (int k = end; k >= columns.from() && water[k] != null && terrain[k] != null; k--) {
            double groundY = axis.yAt(terrain[k].doubleValue() + 1);
            shape.lineTo(columns.right()[k], groundY);
            shape.lineTo(columns.left()[k], groundY);
        }
        shape.closePath();
    }

    /** Block height numbers along the left edge, spaced to stay readable. */
    static void paintHeightScale(Graphics2D g, Rectangle strip, HeightAxis axis) {
        int step = 1;
        for (int candidate : new int[]{1, 2, 5, 10, 20, 50, 100}) {
            step = candidate;
            if (candidate * axis.pixelsPerBlock() >= 16)
                break;
        }
        Font previous = g.getFont();
        g.setFont(previous.deriveFont(Font.PLAIN, 11f));
        g.setColor(new Color(255, 255, 255, 170));
        for (int height = (int) Math.ceil(axis.lowest() / step) * step; height <= axis.lowest()
                + axis.range(); height += step) {
            int y = (int) Math.round(axis.yAt(height));
            g.drawLine(strip.x + 2, y, strip.x + 6, y);
            g.drawString(Integer.toString(height), strip.x + 2, y - 2);
        }
        g.setFont(previous);
    }
}

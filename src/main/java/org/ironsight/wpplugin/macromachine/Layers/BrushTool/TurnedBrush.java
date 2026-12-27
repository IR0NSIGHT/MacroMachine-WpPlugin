package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import org.pepsoft.worldpainter.brushes.AbstractBrush;
import org.pepsoft.worldpainter.brushes.Brush;
import org.pepsoft.worldpainter.brushes.BrushShape;
import org.pepsoft.worldpainter.brushes.RotatedBrush;

/**
 * WorldPainter's rotated brush, which calculates all its strengths anew for
 * every radius, up to a third of a second for a large one. This one only passes
 * the radius on once a strength is read, so the mouse wheel skips the sizes in
 * between.
 */
final class TurnedBrush extends AbstractBrush
{
    private RotatedBrush turned;
    private int radius;
    private float level;

    TurnedBrush(RotatedBrush turned) {
        super(turned.getName());
        this.turned = turned;
        radius = turned.getRadius();
        level = turned.getLevel();
    }

    Brush upright() {
        return turned.getBrush();
    }

    /** Clockwise. */
    int degrees() {
        return turned.getDegrees();
    }

    private RotatedBrush upToDate() {
        turned.setRadius(radius); // both do nothing when it is the same
        turned.setLevel(level);
        return turned;
    }

    @Override
    public float getStrength(int dx, int dy) {
        return upToDate().getStrength(dx, dy);
    }

    @Override
    public float getFullStrength(int dx, int dy) {
        return upToDate().getFullStrength(dx, dy);
    }

    @Override
    public int getEffectiveRadius() {
        return upToDate().getEffectiveRadius();
    }

    @Override
    public int getRadius() {
        return radius;
    }

    @Override
    public void setRadius(int radius) {
        this.radius = radius;
    }

    @Override
    public float getLevel() {
        return level;
    }

    @Override
    public void setLevel(float level) {
        this.level = level;
    }

    @Override
    public BrushShape getBrushShape() {
        return turned.getBrushShape();
    }

    @Override
    public TurnedBrush clone() {
        var clone = (TurnedBrush) super.clone();
        clone.turned = turned.clone();
        return clone;
    }
}

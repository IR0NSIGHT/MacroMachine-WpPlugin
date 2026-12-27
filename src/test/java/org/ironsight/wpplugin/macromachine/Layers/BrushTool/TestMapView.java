package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import java.awt.Point;
import org.pepsoft.worldpainter.BrushControl;
import org.pepsoft.worldpainter.Dimension;
import org.pepsoft.worldpainter.MapDragControl;
import org.pepsoft.worldpainter.WorldPainterView;

/** A map view without WorldPainter's main window. */
public final class TestMapView extends WorldPainterView
{
    private Dimension dimension;
    private boolean drawBrush;
    private boolean dragInhibited;
    private int radius = 10, rotation;
    /** Where it is on the screen; null while no window shows it. */
    private Point corner;

    public TestMapView(Dimension dimension) {
        super(false, false);
        this.dimension = dimension;
    }

    public void showAt(Point corner) {
        this.corner = corner;
    }

    @Override
    public boolean isShowing() {
        return corner != null;
    }

    @Override
    public Point getLocationOnScreen() {
        if (corner == null)
            return super.getLocationOnScreen();
        return new Point(corner);
    }

    @Override
    public Dimension getDimension() {
        return dimension;
    }

    @Override
    public void setDimension(Dimension dimension) {
        this.dimension = dimension;
    }

    @Override
    public void updateStatusBar(int x, int y) {
    }

    @Override
    public boolean isDrawBrush() {
        return drawBrush;
    }

    @Override
    public void setDrawBrush(boolean drawBrush) {
        this.drawBrush = drawBrush;
    }

    @Override
    public MapDragControl getMapDragControl() {
        return new MapDragControl() {
            @Override
            public boolean isMapDraggingInhibited() {
                return dragInhibited;
            }

            @Override
            public void setMapDraggingInhibited(boolean inhibited) {
                dragInhibited = inhibited;
            }
        };
    }

    @Override
    public BrushControl getBrushControl() {
        return new BrushControl() {
            @Override
            public int getRadius() {
                return radius;
            }

            @Override
            public void setRadius(int newRadius) {
                radius = newRadius;
            }

            @Override
            public void increaseRadius(int amount) {
                radius += amount;
            }

            @Override
            public void increaseRadiusByOne() {
                radius++;
            }

            @Override
            public void decreaseRadius(int amount) {
                radius = Math.max(0, radius - amount);
            }

            @Override
            public void decreaseRadiusByOne() {
                decreaseRadius(1);
            }

            @Override
            public int getRotation() {
                return rotation;
            }

            @Override
            public void setRotation(int newRotation) {
                rotation = newRotation;
            }
        };
    }
}

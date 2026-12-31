package org.ironsight.wpplugin.macromachine.Layers.PathBuilder;

import static org.ironsight.wpplugin.macromachine.i18n.Texts.tr;

import java.awt.BasicStroke;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import javax.swing.JComponent;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import org.ironsight.wpplugin.macromachine.Gui.OverlayStyle;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.RiverbedShape.Handle;

/**
 * Edits a {@link Riverbed} on the river's cross section, drawn like the Path
 * Tool's height along the path. The left half has the bed's ends and their
 * Bézier handles, the right half mirrors it. Dragging the middle up or down
 * changes the river's depth, the bank sideways its width, the handles the bed's
 * form. Fires the properties {@link #RIVERBED}, {@link #RIVER_WIDTH} and
 * {@link #DRAGGING}. Disabled, it shows only the blocks.
 */
public class RiverbedEditor extends JComponent
{
    public static final String RIVERBED = "riverbed", RIVER_WIDTH = "riverWidth", DRAGGING = "dragging";
    static final float MAX_RADIUS = 100;
    /** Blocks of land shown at least beside the river. */
    static final int BANK = 4;
    private static final int MARGIN = 24, TOP = 22, BOTTOM = 14;
    /** An end dragged to the edge stays visible. */
    private static final int NODE_MARGIN = 12;

    /**
     * What can be dragged. Handles last: one that lies on its end is the one to
     * grab, or it could never be pulled away again.
     */
    enum Grip {
        BANK, MIDDLE, BANK_HANDLE, MIDDLE_HANDLE
    }

    /**
     * Where blocks are on the screen; {@code middle}: pixel column of the river's.
     */
    private record View(double middle, BlockProfile.HeightAxis axis) {
        double xAt(double offset) {
            return middle + offset * axis.pixelsPerBlock();
        }

        double offsetAt(double x) {
            return (x - middle) / axis.pixelsPerBlock();
        }
    }

    /** The curve, its ends and handles; off: only the blocks. */
    private final JToggleButton overlay = new JToggleButton(tr("overlays.title"),
            LucideIcons.icon("eye", 14, OverlayStyle.TEXT), true);
    /** Off: the bed in whole blocks; on: in layers of snow. */
    private final JToggleButton fractions = new JToggleButton(tr("pathTool.riverbed.blocks"));
    /** Snow has eight layers a block, also in WorldPainter's smooth snow. */
    static final int SNOW_LAYERS = 8;
    private Riverbed riverbed = Riverbed.DEFAULT;
    private float radius = 8;
    private int waterLevel = 62;
    private Grip hovered, dragged;
    /**
     * From the mouse to the dragged grip, so grabbing it off centre moves nothing.
     */
    private int grabX, grabY;
    /**
     * Kept while dragging: the scale must not change under the mouse, and going
     * back must bring back what a limit changed on the way.
     */
    private View dragView;
    private Riverbed dragStart;
    /** The river's depth in blocks then. */
    private float dragStartBlocks;

    public RiverbedEditor() {
        setName("PathTool.RiverbedEditor");
        setToolTipText(tr("pathTool.riverbed.tooltip"));
        setPreferredSize(new Dimension(560, 300));
        var mouse = new Mouse();
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        overlay.setName("PathTool.RiverbedOverlay");
        overlay.setFocusable(false);
        OverlayStyle.smallButton(overlay);
        overlay.setSelectedIcon(LucideIcons.icon("eye", 14, OverlayStyle.ON_ACCENT));
        overlay.addItemListener(event -> repaint());
        add(overlay);
        fractions.setName("PathTool.RiverbedFractions");
        fractions.setFocusable(false);
        OverlayStyle.smallButton(fractions);
        fractions.addItemListener(event -> {
            fractions.setText(
                    fractions.isSelected() ? tr("pathTool.riverbed.fractions") : tr("pathTool.riverbed.blocks"));
            doLayout();
            repaint();
        });
        add(fractions);
    }

    @Override
    public void doLayout() {
        var size = overlay.getPreferredSize();
        overlay.setBounds(getWidth() - size.width - 6, 4, size.width, size.height);
        int width = fractions.getPreferredSize().width;
        fractions.setBounds(overlay.getX() - width - 6, 4, width, size.height);
    }

    public Riverbed riverbed() {
        return riverbed;
    }

    public void setRiverbed(Riverbed riverbed) {
        var before = this.riverbed;
        this.riverbed = riverbed;
        firePropertyChange(RIVERBED, before, riverbed);
        repaint();
    }

    /** The river's radius in blocks the bed is shown for. */
    public void setRadius(float radius) {
        float before = riverWidth();
        this.radius = Math.max(1, Math.min(MAX_RADIUS, radius));
        firePropertyChange(RIVER_WIDTH, before, riverWidth());
        repaint();
    }

    boolean dragging() {
        return dragged != null;
    }

    /** Only the blocks are left without them. */
    private boolean showsGrips() {
        return isEnabled() && overlay.isSelected();
    }

    float riverWidth() {
        return 2 * radius;
    }

    private float depthBlocks() {
        return riverbed.depth().blocks(riverWidth());
    }

    /** The height of the river's topmost block of water. */
    public void setWaterLevel(int waterLevel) {
        this.waterLevel = waterLevel;
        repaint();
    }

    /** The tooltip would cover the bed while a grip is in use. */
    @Override
    public String getToolTipText(MouseEvent event) {
        return hovered != null || dragged != null ? null : super.getToolTipText(event);
    }

    /** Fits the river, its banks and some ground below the bed and its handles. */
    private View view() {
        if (dragView != null)
            return dragView;
        var shape = riverbed.shape();
        double deepest = riverbed.blocksFor(
                Math.max(1, Math.max(shape.bankHandle().depth(), shape.middleHandle().depth())), riverWidth());
        double high = waterLevel + 1, low = high - deepest;
        double ground = low - Math.max(3, (high - low) * 0.3), air = high + 2;
        double top = TOP, bottom = Math.max(TOP + 1, getHeight() - BOTTOM);
        double perBlock = Math.min(Math.max(1, getWidth() - 2 * MARGIN) / (2.0 * (radius + BANK)),
                (bottom - top) / (air - ground));
        double range = (bottom - top) / perBlock;
        return new View(getWidth() / 2.0,
                new BlockProfile.HeightAxis(top, bottom, (ground + air) / 2 - range / 2, range));
    }

    /** Where a grip is drawn. */
    Point pointOf(Grip grip) {
        var shape = riverbed.shape();
        var at = switch (grip) {
            case BANK -> new Handle(0, 0);
            case MIDDLE -> new Handle(1, 1);
            case BANK_HANDLE -> shape.bankHandle();
            case MIDDLE_HANDLE -> shape.middleHandle();
        };
        var view = view();
        return new Point((int) Math.round(view.xAt((at.position() - 1) * radius)),
                (int) Math.round(view.axis().yAt(waterLevel + 1 - riverbed.blocksFor(at.depth(), riverWidth()))));
    }

    private Grip gripAt(Point point) {
        if (!showsGrips())
            return null;
        Grip nearest = null;
        double best = PathTool.NODE_HIT_RADIUS * PathTool.NODE_HIT_RADIUS;
        for (var grip : Grip.values()) {
            double distance = pointOf(grip).distanceSq(point);
            if (distance <= best) {
                best = distance;
                nearest = grip;
            }
        }
        return nearest;
    }

    private void hover(Grip grip) {
        if (grip == hovered)
            return;
        hovered = grip;
        setCursor(grip == null ? null : Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        repaint();
    }

    private void dragTo(Point mouse) {
        if (dragged == Grip.BANK) {
            // whole blocks, and never out of sight
            setRadius(Math.round(-dragView.offsetAt(Math.max(NODE_MARGIN, mouse.x + grabX))));
            // the river stays as deep: its relation to the width has to follow
            if (!dragStart.depth().absoluteDepth())
                setRiverbed(new Riverbed(dragStart.shape(), new RiverDepth(dragStartBlocks / riverWidth(), false)));
            return;
        }
        var axis = dragView.axis();
        double y = Math.max(axis.top(), Math.min(axis.bottom(), mouse.y + grabY));
        float blocks = (float) (waterLevel + 1 - axis.heightAt(y));
        var shape = dragStart.shape();
        var depth = dragStart.depth();
        float share = (float) dragStart.shareFor(blocks, riverWidth());
        var handle = new Handle((float) (1 + dragView.offsetAt(mouse.x + grabX) / radius), share);
        setRiverbed(switch (dragged) {
            case BANK_HANDLE -> new Riverbed(shape.withBankHandle(handle), depth);
            case MIDDLE_HANDLE -> new Riverbed(shape.withMiddleHandle(handle), depth);
            default -> new Riverbed(shape, RiverDepth.ofBlocks(blocks, depth.absoluteDepth(), riverWidth()));
        });
    }

    private class Mouse extends MouseAdapter
    {
        @Override
        public void mousePressed(MouseEvent event) {
            var grip = gripAt(event.getPoint());
            if (!SwingUtilities.isLeftMouseButton(event) || grip == null)
                return;
            var point = pointOf(grip);
            grabX = point.x - event.getX();
            grabY = point.y - event.getY();
            dragView = view();
            dragStart = riverbed;
            dragStartBlocks = depthBlocks();
            dragged = grip;
            repaint();
            firePropertyChange(DRAGGING, false, true);
        }

        @Override
        public void mouseDragged(MouseEvent event) {
            if (dragged != null)
                dragTo(event.getPoint());
        }

        @Override
        public void mouseReleased(MouseEvent event) {
            if (dragged == null || !SwingUtilities.isLeftMouseButton(event))
                return;
            dragged = null;
            dragView = null;
            dragStart = null;
            hover(gripAt(event.getPoint()));
            repaint();
            firePropertyChange(DRAGGING, true, false);
        }

        @Override
        public void mouseMoved(MouseEvent event) {
            hover(gripAt(event.getPoint()));
        }

        @Override
        public void mouseExited(MouseEvent event) {
            if (dragged == null)
                hover(null);
        }
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        var g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            var strip = new Rectangle(0, 0, getWidth(), getHeight());
            g.setFont(OverlayStyle.font(Font.BOLD, 13f));
            g.setColor(OverlayStyle.TEXT_MUTED);
            g.drawString(tr("pathTool.riverbed.strip"), 10, 15);
            g.clipRect(2, 18, getWidth() - 4, getHeight() - 18);
            g.setFont(OverlayStyle.font(Font.PLAIN, 11f));
            paintSection(g, strip, view());
            if (showsGrips()) {
                if (dragged == Grip.BANK || dragged == Grip.MIDDLE)
                    paintAxis(g);
                paintBed(g);
                paintGrips(g);
            }
        } finally {
            g.dispose();
        }
    }

    /** The terrain in the river as shown: in whole blocks or layers of snow. */
    double bedAt(float distance) {
        return waterLevel - (fractions.isSelected()
                ? Math.round(riverbed.depthAt(radius, distance) * SNOW_LAYERS) / (double) SNOW_LAYERS
                : riverbed.blocksAt(radius, distance));
    }

    /** The river between its level banks, as many blocks as the width shows. */
    private void paintSection(Graphics2D g, Rectangle strip, View view) {
        int half = (int) Math.ceil(getWidth() / 2.0 / view.axis().pixelsPerBlock());
        int count = 2 * half;
        var terrain = new Double[count];
        var water = new Integer[count];
        double[] left = new double[count], right = new double[count];
        for (int i = 0; i < count; i++) {
            float distance = Math.abs(i - half + 0.5f);
            boolean river = distance <= radius;
            terrain[i] = river ? bedAt(distance) : waterLevel;
            water[i] = river ? waterLevel : null;
            left[i] = view.xAt(i - half);
            right[i] = view.xAt(i - half + 1);
        }
        BlockProfile.paintGround(g, strip, terrain, water, new BlockProfile.Columns(0, count - 1, left, right),
                view.axis());
        BlockProfile.paintHeightScale(g, strip, view.axis());
    }

    /** The bed's curve and its mirror image, before they are rounded to blocks. */
    private void paintBed(Graphics2D g) {
        Point bank = pointOf(Grip.BANK), bankHandle = pointOf(Grip.BANK_HANDLE);
        Point middle = pointOf(Grip.MIDDLE), middleHandle = pointOf(Grip.MIDDLE_HANDLE);
        int mirror = getWidth();
        var bed = new Path2D.Double();
        bed.moveTo(bank.x, bank.y);
        bed.curveTo(bankHandle.x, bankHandle.y, middleHandle.x, middleHandle.y, middle.x, middle.y);
        bed.curveTo(mirror - middleHandle.x, middleHandle.y, mirror - bankHandle.x, bankHandle.y, mirror - bank.x,
                bank.y);
        g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(PathTool.STRIP_INACTIVE);
        g.draw(bed);
    }

    /** The line the dragged end can move along, as far as it can go. */
    private void paintAxis(Graphics2D g) {
        var axis = dragView.axis();
        var end = pointOf(dragged);
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10, new float[]{6, 4}, 0));
        g.setColor(OverlayStyle.ACCENT);
        g.draw(dragged == Grip.BANK
                ? new Line2D.Double(NODE_MARGIN, end.y, dragView.xAt(-1), end.y)
                : new Line2D.Double(end.x, axis.yAt(waterLevel), end.x,
                        Math.min(axis.bottom(), axis.yAt(waterLevel + 1 - RiverDepth.MAX_BLOCKS))));
    }

    private void paintGrips(Graphics2D g) {
        PathTool.strokeHandle(g, new Line2D.Double(pointOf(Grip.BANK), pointOf(Grip.BANK_HANDLE)), 1.5f);
        PathTool.strokeHandle(g, new Line2D.Double(pointOf(Grip.MIDDLE), pointOf(Grip.MIDDLE_HANDLE)), 1.5f);
        var active = dragged != null ? dragged : hovered;
        for (var end : new Grip[]{Grip.BANK, Grip.MIDDLE})
            PathTool.paintNode(g, pointOf(end), dragged == end, dragged == null && hovered == end,
                    PathTool.STRIP_INACTIVE);
        for (var handle : new Grip[]{Grip.BANK_HANDLE, Grip.MIDDLE_HANDLE})
            PathTool.paintRoundHandle(g, pointOf(handle), active == handle);
        if (active == Grip.BANK || active == Grip.MIDDLE) {
            float blocks = active == Grip.BANK ? riverWidth() : depthBlocks();
            var point = pointOf(active);
            PathTool.paintChip(g,
                    (active == Grip.BANK ? "\u2194 " : "\u2193 ") + PathTool.formatValue(Math.round(blocks * 10) / 10f),
                    point.x + 14, point.y + 18, OverlayStyle.TEXT, true);
        }
    }
}

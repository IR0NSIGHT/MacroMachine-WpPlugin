package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import static org.ironsight.wpplugin.macromachine.i18n.Texts.tr;

import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import org.ironsight.wpplugin.macromachine.Gui.ItemPicker.GridPicker;
import org.ironsight.wpplugin.macromachine.Gui.OverlayStyle;
import org.pepsoft.worldpainter.brushes.Brush;

/**
 * The brush in use, on the map below the toolbar: its tile from the picker with
 * WorldPainter's radius, rotation and intensity. A click opens the picker.
 */
final class BrushCard extends JComponent
{
    private static final Font VALUE_FONT = OverlayStyle.font(Font.PLAIN, 12f);

    private final BrushTool<?> tool;
    private final BrushPicker picker;
    private boolean hovered;

    BrushCard(BrushTool<?> tool, BrushPicker picker, Runnable open) {
        this.tool = tool;
        this.picker = picker;
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setToolTipText(tr("brush.card.tooltip"));
        addMouseListener(new MouseAdapter() {
            private boolean pressed;

            @Override
            public void mouseEntered(MouseEvent event) {
                hover(true);
            }

            @Override
            public void mouseExited(MouseEvent event) {
                hover(false);
            }

            // press and release, not mouseClicked: Swing drops the click when the
            // mouse moves in between
            @Override
            public void mousePressed(MouseEvent event) {
                pressed = SwingUtilities.isLeftMouseButton(event);
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                if (pressed && SwingUtilities.isLeftMouseButton(event) && contains(event.getPoint()))
                    open.run();
                pressed = false;
            }
        });
    }

    private void hover(boolean hovered) {
        this.hovered = hovered;
        repaint();
    }

    private List<String> nameLines() {
        return GridPicker.wrap(BrushPicture.name(tool.getBrush()), getFontMetrics(GridPicker.nameFont()),
                GridPicker.TILE - 16);
    }

    /** WorldPainter's settings of the brush. */
    List<String> values() {
        Brush brush = tool.getBrush();
        int degrees = BrushPicture.degrees(brush);
        return List.of(
                degrees == 0
                        ? tr("brush.card.radius", tool.getRadius())
                        : tr("brush.card.radiusTurned", tool.getRadius(), degrees),
                tr("brush.card.intensity", Math.round(tool.getLevel() * 100)));
    }

    @Override
    public Dimension getPreferredSize() {
        if (tool.getBrush() == null)
            return new Dimension();
        return new Dimension(GridPicker.TILE,
                BrushPicker.nameTop(new Rectangle(GridPicker.TILE, 0))
                        + nameLines().size() * getFontMetrics(GridPicker.nameFont()).getHeight()
                        + values().size() * getFontMetrics(VALUE_FONT).getHeight() + 8);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        if (tool.getBrush() == null)
            return;
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            var tile = new Rectangle(getSize());
            picker.paintSurface(g, tile, false, false);
            picker.paintBrush(g, tile, tool.getBrush(), () -> BrushPicture.degrees(tool.getBrush()), this);
            if (hovered)
                picker.paintClickHint(g, BrushPicker.pictureRect(tile), tr("brush.card.change"));
            int y = picker.paintName(g, tile, BrushPicker.nameTop(tile), nameLines());
            g.setFont(VALUE_FONT);
            g.setColor(picker.muted());
            var metrics = g.getFontMetrics();
            for (String value : values()) {
                g.drawString(value, tile.x + 8, y + metrics.getAscent());
                y += metrics.getHeight();
            }
        } finally {
            g.dispose();
        }
    }
}

package org.ironsight.wpplugin.macromachine.Layers.WaterBrush;

import java.awt.*;
import java.io.File;
import java.util.List;
import javax.swing.*;
import org.ironsight.wpplugin.macromachine.Gui.OverlayStyle;
import org.ironsight.wpplugin.macromachine.Gui.SettledCapture;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.BrushScreenshotWorld;

/**
 * Development harness: the Water Brush's HUD on WorldPainter's own map view of
 * a default (Perlin noise) world. Paints a strip of raised water and a
 * flattened lake on dry land, then writes PNGs of the HUD in both modes, of its
 * menus and of the Set default water level panel. Usage:
 * {@code WaterBrushScreenshot <output dir>}.
 */
public final class WaterBrushScreenshot
{
    public static void main(String[] args) throws Exception {
        File out = new File(args.length > 0 ? args[0] : "target/water-brush-screens");
        out.mkdirs();
        var map = new BrushScreenshotWorld();
        var view = map.view;
        var world = map.dimension;
        var site = map.site;
        var brush = new WaterBrush();
        SwingUtilities.invokeAndWait(() -> {
            map.show(brush);
            // a stream of raised water left of the site, a flattened lake right of it
            for (int step = 0; step < 6; step++)
                stroke(brush, site.x - 120 + step * 8, site.y - 30 + step * 6, 6);
            brush.setMode(WaterBrush.Mode.FLATTEN);
            brush.setAutoTarget(false); // flatten to the set target, not the surface each stroke starts on
            brush.setTarget(WaterStroke.surfaceOrTerrain(world, site.x + 60, site.y) + 3);
            for (int step = 0; step < 4; step++)
                stroke(brush, site.x + 40 + step * 14, site.y + step * 4, 12);
            brush.setMode(WaterBrush.Mode.RAISE_LOWER);
            brush.clearMessage();
            brush.hover(new Point(site.x - 100, site.y - 15));
        });
        save(view, new File(out, "water-brush-raise-lower.png"));
        SwingUtilities.invokeAndWait(() -> {
            brush.setMode(WaterBrush.Mode.FLATTEN);
            brush.clearMessage();
            brush.hover(new Point(site.x + 60, site.y + 6));
        });
        save(view, new File(out, "water-brush-flatten.png"));
        for (String menu : List.of("tool-settings", "fluid")) {
            var shown = new JPopupMenu[1];
            SwingUtilities.invokeAndWait(() -> {
                shown[0] = OverlayStyle.popup(menu.equals("fluid") ? brush.fluidMenu() : brush.settingsMenu());
                shown[0].show(view, 40, 50);
            });
            save(shown[0], new File(out, "water-brush-" + menu + (menu.equals("fluid") ? "-menu.png" : ".png")));
            SwingUtilities.invokeAndWait(() -> shown[0].setVisible(false));
        }
        SwingUtilities.invokeAndWait(brush::openDefaultWaterLevel);
        save(view, new File(out, "water-brush-default-level.png"));
        System.exit(0);
    }

    /**
     * One stroke of {@code ticks} ticks at a block, as holding the mouse button
     * does.
     */
    private static void stroke(WaterBrush brush, int x, int y, int ticks) {
        for (int tick = 0; tick < ticks; tick++)
            brush.tick(x, y, false, tick == 0, 1f);
        brush.finished();
    }

    /** Once the map tiles have rendered and the HUD's animations have ended. */
    private static void save(JComponent component, File file) throws Exception {
        SettledCapture.save(component, file);
    }
}

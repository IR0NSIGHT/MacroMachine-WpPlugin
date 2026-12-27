package org.ironsight.wpplugin.macromachine.Layers.HeightBrush;

import java.awt.Point;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import javax.imageio.ImageIO;
import org.pepsoft.worldpainter.brushes.BitmapBrush;
import org.pepsoft.worldpainter.brushes.Brush;
import java.io.File;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import org.ironsight.wpplugin.macromachine.Gui.OverlayStyle;
import org.ironsight.wpplugin.macromachine.Gui.SettledCapture;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.BrushScreenshotWorld;

/**
 * Development harness: the Height Brush's HUD on WorldPainter's own map view of
 * a default (Perlin noise) world, with a raised ridge, a flattened plateau and
 * a mountain. Writes PNGs of the HUD while raising and flattening, and of the
 * Mode and Tool menus, and of the brush picker. Usage:
 * {@code HeightBrushScreenshot <output dir>}.
 */
public final class HeightBrushScreenshot
{
    public static void main(String[] args) throws Exception {
        File out = new File(args.length > 0 ? args[0] : "target/height-brush-screens");
        out.mkdirs();
        var map = new BrushScreenshotWorld();
        var view = map.view;
        var site = map.site;
        var brush = new HeightBrush();
        SwingUtilities.invokeAndWait(() -> {
            map.show(brush);
            brush.setMode(HeightBrush.Mode.FLATTEN);
            brush.setLevel(0.9f);
            brush.setAutoTarget(false); // one plateau, a little above the terrain
            brush.setTarget(map.dimension.getHeightAt(site.x + 60, site.y) + 6);
            for (int step = 0; step < 5; step++) {
                hold(brush, site.x + 50 + step * 12, site.y + step * 5, 10);
                brush.finished();
            }
            brush.setMode(HeightBrush.Mode.MOUNTAIN);
            brush.setRadius(28);
            brush.setLevel(0.5f);
            hold(brush, site.x + 10, site.y - 45, 25);
            brush.finished();
            brush.setRadius(18);
            brush.setMode(HeightBrush.Mode.RAISE_LOWER);
            for (int step = 0; step < 6; step++) {
                hold(brush, site.x - 85 + step * 8, site.y - 30 + step * 6, 5);
                brush.finished();
            }
            hold(brush, site.x - 37, site.y + 6, 3); // the running stroke shows its change
            brush.clearMessage();
            brush.hover(new Point(site.x - 37, site.y + 6));
        });
        SettledCapture.save(view, new File(out, "height-brush-raise-lower.png"));
        SwingUtilities.invokeAndWait(() -> {
            brush.finished();
            brush.setMode(HeightBrush.Mode.FLATTEN);
            brush.clearMessage();
            brush.hover(new Point(site.x + 75, site.y + 10));
        });
        SettledCapture.save(view, new File(out, "height-brush-flatten.png"));
        Point at = view.worldToView(map.site.x + 25, map.site.y + 5);
        double block = view.worldToView(0, 0, 1024, 1024).width / 1024.0, reach = 30.5 * block;
        Brush round = brush.getBrush();
        File ridge = ridge();
        SwingUtilities.invokeAndWait(() -> {
            brush.setMode(HeightBrush.Mode.PLACE_MOUNTAIN);
            brush.setBrush(new BitmapBrush(ridge));
            brush.setRadius(30);
            brush.hover(new Point(site.x + 25, site.y + 5));
            brush.clearMessage();
        });
        Thread.sleep(500);
        SettledCapture.save(view, new File(out, "height-brush-before-placing.png"));
        SwingUtilities.invokeAndWait(() -> {
            map.drag(at.x + block / 2, at.y + block / 2, at.x + block / 2, at.y + block / 2);
            map.drag(at.x + reach, at.y, at.x + reach * 1.7, at.y); // wider
            map.drag(at.x + block / 2, at.y - reach - 28, at.x + 60, at.y - reach - 10); // and turned
            brush.clearMessage();
        });
        SwingUtilities.invokeAndWait(() -> { // the anchor beside it
            map.drag(at.x + block / 2, at.y + block / 2 + 34, at.x + 250, at.y + 190);
            brush.clearMessage();
        });
        Thread.sleep(500);
        SettledCapture.save(view, new File(out, "height-brush-place-mountain.png"));
        SwingUtilities.invokeAndWait(() -> { // a click on the node
            map.drag(at.x + block / 2, at.y + block / 2, at.x + block / 2, at.y + block / 2);
            brush.clearMessage();
        });
        SettledCapture.save(view, new File(out, "height-brush-apply-strength.png"));
        SwingUtilities.invokeAndWait(() -> {
            brush.placed().remove();
            brush.setBrush(round);
            brush.setRadius(18);
            brush.setMode(HeightBrush.Mode.RAISE_LOWER);
            brush.setTransformWater(true);
        });
        saveMenu(map, brush.modeMenu(), new File(out, "height-brush-mode-menu.png"));
        saveMenu(map, brush.settingsMenu(), new File(out, "height-brush-tool-settings.png"));
        SwingUtilities.invokeAndWait(brush::openPicker);
        SettledCapture.save(view, new File(out, "height-brush-picker.png"));
        SwingUtilities.invokeAndWait(() -> brush.picker().brightToggle().doClick());
        SettledCapture.save(view, new File(out, "height-brush-picker-bright.png"));
        System.exit(0);
    }

    private static void saveMenu(BrushScreenshotWorld map, JPopupMenu menu, File file) throws Exception {
        SwingUtilities.invokeAndWait(() -> OverlayStyle.popup(menu).show(map.view, 40, 50));
        SettledCapture.save(menu, file);
        SwingUtilities.invokeAndWait(() -> menu.setVisible(false));
    }

    /** Holds the left mouse button on a block for some ticks. */
    private static void hold(HeightBrush brush, int x, int y, int ticks) {
        for (int tick = 0; tick < ticks; tick++)
            brush.tick(x, y, false, tick == 0, 1f);
    }

    /** A brush image of 180 by 180 pixels: a mountain with ridges. */
    private static File ridge() throws IOException {
        var image = new BufferedImage(180, 180, BufferedImage.TYPE_USHORT_GRAY);
        for (int y = 0; y < 180; y++)
            for (int x = 0; x < 180; x++) {
                double angle = Math.atan2(y - 90, x - 90), out = Math.hypot(x - 90, y - 90) / 90;
                double height = Math.max(0, 1 - out * (1.05 + 0.2 * Math.cos(5 * angle + 4 * out)));
                image.getRaster().setSample(x, y, 0, (int) (65535 * Math.pow(height, 1.3)));
            }
        File file = new File(Files.createTempDirectory("brush").toFile(), "Ridge.png");
        ImageIO.write(image, "png", file);
        file.deleteOnExit();
        file.getParentFile().deleteOnExit();
        return file;
    }
}

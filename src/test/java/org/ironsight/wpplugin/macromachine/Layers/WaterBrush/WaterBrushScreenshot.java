package org.ironsight.wpplugin.macromachine.Layers.WaterBrush;

import java.awt.*;
import java.io.File;
import java.util.List;
import javax.swing.*;
import org.ironsight.wpplugin.macromachine.Gui.OverlayStyle;
import org.ironsight.wpplugin.macromachine.Gui.SettledCapture;
import org.pepsoft.worldpainter.*;
import org.pepsoft.worldpainter.Dimension;
import org.pepsoft.worldpainter.biomeschemes.CustomBiomeManager;
import org.pepsoft.worldpainter.brushes.Brush;
import org.pepsoft.worldpainter.brushes.SymmetricBrush;

/**
 * Development harness: the Water Brush's HUD on WorldPainter's own map view of
 * a default (Perlin noise) world. Paints a strip of raised water and a
 * flattened lake on dry land, then writes PNGs of the HUD in both modes, of its
 * menus and of the Set default water level panel. Usage:
 * {@code WaterBrushScreenshot <output dir>}.
 */
public final class WaterBrushScreenshot
{
    /** WorldPainter's New World defaults (Minecraft 1.18+ heights). */
    private static final int MIN_HEIGHT = -64, MAX_HEIGHT = 320, BASE_HEIGHT = 58, WATER_LEVEL = 62;
    private static final int ZOOM = 2, RADIUS = 18;

    public static void main(String[] args) throws Exception {
        File out = new File(args.length > 0 ? args[0] : "target/water-brush-screens");
        out.mkdirs();
        // WorldPainter's map view and layer manager read these singletons
        if (Configuration.getInstance() == null)
            Configuration.setInstance(new Configuration());
        if (org.pepsoft.worldpainter.plugins.WPPluginManager.getInstance() == null)
            org.pepsoft.worldpainter.plugins.WPPluginManager.initialise(java.util.UUID.randomUUID(), null);
        Dimension dimension = null;
        Point centre = null;
        // the first seed with low dry land near the middle (where water shows best)
        for (long seed = 1; centre == null; seed++) {
            dimension = noiseWorld(seed);
            centre = lowDryLand(dimension);
            if (centre == null && seed == 30)
                centre = new Point(512, 512);
        }
        final Dimension world = dimension;
        final Point site = centre;
        var view = new HarnessView(world);
        var brush = new WaterBrush();
        SwingUtilities.invokeAndWait(() -> {
            var frame = new JFrame("Water Brush");
            view.setLayout(null);
            view.setDrawBrush(false);
            view.setPreferredSize(new java.awt.Dimension(1200, 720));
            frame.setContentPane(view);
            frame.pack();
            frame.setLocation(100, 40);
            frame.setVisible(true);
            view.setZoom(ZOOM);
            view.moveTo(site);
            brush.setView(view);
            Brush shape = SymmetricBrush.COSINE_CIRCLE.clone();
            brush.setBrush(shape);
            brush.setRadius(RADIUS); // as WorldPainter's radius control does
            brush.setLevel(0.5f);
            try {
                brush.setActive(true);
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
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
        for (String menu : List.of("water", "fluid")) {
            var shown = new JPopupMenu[1];
            SwingUtilities.invokeAndWait(() -> {
                shown[0] = OverlayStyle.popup(menu.equals("water") ? brush.waterMenu() : brush.fluidMenu());
                shown[0].show(view, 40, 50);
            });
            save(shown[0], new File(out, "water-brush-" + menu + "-menu.png"));
            SwingUtilities.invokeAndWait(() -> shown[0].setVisible(false));
        }
        SwingUtilities.invokeAndWait(brush::openDefaultWaterLevel);
        save(view, new File(out, "water-brush-default-level.png"));
        System.exit(0);
    }

    /**
     * WorldPainter's map view without WorldPainter's main window: the brush and
     * map-drag controls are App's otherwise, which needs the JIDE docking library
     * (and JIDE then nags about its unsigned use).
     */
    private static final class HarnessView extends WorldPainter
    {
        private boolean dragInhibited;
        private int radius = RADIUS, rotation;

        HarnessView(Dimension dimension) {
            super(dimension, ColourScheme.DEFAULT, new CustomBiomeManager());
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

    /**
     * A world as WorldPainter's New World makes it by default: Perlin noise
     * grassland around the base height with water below the water level, 1024 x
     * 1024 blocks.
     */
    private static Dimension noiseWorld(long seed) {
        TileFactory tileFactory = TileFactoryFactory.createNoiseTileFactory(seed, Terrain.GRASS, MIN_HEIGHT, MAX_HEIGHT,
                BASE_HEIGHT, WATER_LEVEL, false, true, 20f, 1.0);
        World2 world = new World2(DefaultPlugin.JAVA_ANVIL_1_19, MIN_HEIGHT, MAX_HEIGHT);
        Dimension dimension = new Dimension(world, "Surface", seed, tileFactory, Dimension.Anchor.NORMAL_DETAIL);
        int tiles = 1024 / Constants.TILE_SIZE;
        for (int tileX = 0; tileX < tiles; tileX++)
            for (int tileY = 0; tileY < tiles; tileY++)
                dimension.addTile(tileFactory.createTile(tileX, tileY));
        return dimension;
    }

    /**
     * A site near the middle with dry land a few blocks above the water across 300
     * x 120 blocks; null if this world has none.
     */
    private static Point lowDryLand(Dimension dimension) {
        for (int radius = 0; radius <= 320; radius += 16)
            for (int dx = -radius; dx <= radius; dx += 16)
                for (int dy = -radius; dy <= radius; dy += 16) {
                    if (Math.max(Math.abs(dx), Math.abs(dy)) != radius)
                        continue;
                    Point centre = new Point(512 + dx, 512 + dy);
                    if (isLowDryLand(dimension, centre))
                        return centre;
                }
        return null;
    }

    /** Nine in ten samples are dry, at most 14 blocks above the water. */
    private static boolean isLowDryLand(Dimension dimension, Point centre) {
        int samples = 0, low = 0;
        for (int ox = -150; ox <= 150; ox += 10)
            for (int oy = -60; oy <= 60; oy += 10) {
                float height = dimension.getHeightAt(centre.x + ox, centre.y + oy);
                samples++;
                if (height >= WATER_LEVEL + 1 && height <= WATER_LEVEL + 14)
                    low++;
            }
        return low * 10 >= samples * 9;
    }
}

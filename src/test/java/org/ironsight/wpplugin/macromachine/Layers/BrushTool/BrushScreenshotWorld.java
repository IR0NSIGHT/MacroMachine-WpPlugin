package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import java.awt.Point;
import java.awt.event.InputEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.util.ArrayList;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import javax.swing.JFrame;
import org.pepsoft.worldpainter.*;
import org.pepsoft.worldpainter.Dimension;
import org.pepsoft.worldpainter.biomeschemes.CustomBiomeManager;
import org.pepsoft.worldpainter.brushes.BrushShape;
import org.pepsoft.worldpainter.brushes.BitmapBrush;
import org.pepsoft.worldpainter.brushes.Brush;
import org.pepsoft.worldpainter.brushes.SymmetricBrush;

/**
 * What the brush tools' screenshot harnesses share: WorldPainter's own map view
 * of a default (Perlin noise) world, centred on a site of low dry land.
 */
public final class BrushScreenshotWorld
{
    /** WorldPainter's New World defaults (Minecraft 1.18+ heights). */
    private static final int MIN_HEIGHT = -64, MAX_HEIGHT = 320, BASE_HEIGHT = 58, WATER_LEVEL = 62;
    private static final int ZOOM = 2, RADIUS = 18;

    public final Dimension dimension;
    public final Point site;
    public final WorldPainter view;
    /** The tool's own mouse listener. */
    private MouseAdapter toolMouse;

    public BrushScreenshotWorld() {
        // WorldPainter's map view and layer manager read these singletons
        if (Configuration.getInstance() == null)
            Configuration.setInstance(new Configuration());
        if (org.pepsoft.worldpainter.plugins.WPPluginManager.getInstance() == null)
            org.pepsoft.worldpainter.plugins.WPPluginManager.initialise(java.util.UUID.randomUUID(), null);
        Dimension world = null;
        Point centre = null;
        // the first seed with low dry land near the middle (where water shows best)
        for (long seed = 1; centre == null; seed++) {
            world = noiseWorld(seed);
            centre = lowDryLand(world);
            if (centre == null && seed == 30)
                centre = new Point(512, 512);
        }
        dimension = world;
        site = centre;
        view = new HarnessView(world);
    }

    /** Shows the map in a window and activates the tool with a round brush. */
    public void show(BrushTool<?> tool) {
        var frame = new JFrame(tool.getName());
        view.setLayout(null);
        view.setBrushShape(BrushShape.CIRCLE); // WorldPainter has one before it starts a tool
        view.setPreferredSize(new java.awt.Dimension(1200, 720));
        frame.setContentPane(view);
        frame.pack();
        frame.setLocation(100, 40);
        frame.setVisible(true);
        view.setZoom(ZOOM);
        view.moveTo(site);
        tool.setBrushLibrary(new PaletteBrushes(tool));
        tool.setView(view);
        tool.setBrush(SymmetricBrush.COSINE_CIRCLE);
        tool.setRadius(RADIUS); // as WorldPainter's radius control does
        tool.setLevel(0.5f);
        try {
            tool.setActive(true);
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
        // the harness places the cursor; the real mouse over the window must not
        for (var listener : view.getMouseMotionListeners())
            view.removeMouseMotionListener(listener);
        for (var listener : view.getMouseListeners()) {
            view.removeMouseListener(listener);
            if (listener instanceof MouseAdapter adapter && adapter.getClass().getName().startsWith("org.ironsight"))
                toolMouse = adapter;
        }
    }

    /** Drags with the left button, in view coordinates. */
    public void drag(double fromX, double fromY, double toX, double toY) {
        toolMouse.mousePressed(leftButton(MouseEvent.MOUSE_PRESSED, fromX, fromY));
        toolMouse.mouseDragged(leftButton(MouseEvent.MOUSE_DRAGGED, toX, toY));
        toolMouse.mouseReleased(leftButton(MouseEvent.MOUSE_RELEASED, toX, toY));
    }

    private MouseEvent leftButton(int id, double x, double y) {
        return new MouseEvent(view, id, 0, id == MouseEvent.MOUSE_RELEASED ? 0 : InputEvent.BUTTON1_DOWN_MASK,
                (int) Math.round(x), (int) Math.round(y), 1, false, MouseEvent.BUTTON1);
    }

    /**
     * WorldPainter's built-in brushes, in the order of its palette, and those in
     * the sub folders of the directory in the system property {@code brushes}.
     */
    private record PaletteBrushes(BrushTool<?> tool, List<Entry> brushes) implements BrushLibrary {
        PaletteBrushes(BrushTool<?> tool) {
            this(tool, new ArrayList<>());
            for (Brush brush : List.of(SymmetricBrush.SPIKE_CIRCLE, SymmetricBrush.SPIKE_SQUARE,
                    bitmap("noise", "Noise"), SymmetricBrush.LINEAR_CIRCLE, SymmetricBrush.LINEAR_SQUARE,
                    bitmap("cracked_earth", "Cracks"), SymmetricBrush.COSINE_CIRCLE, SymmetricBrush.COSINE_SQUARE,
                    SymmetricBrush.CONSTANT_CIRCLE, SymmetricBrush.PLATEAU_CIRCLE, SymmetricBrush.PLATEAU_SQUARE,
                    SymmetricBrush.CONSTANT_SQUARE, SymmetricBrush.DOME_CIRCLE, SymmetricBrush.DOME_SQUARE))
                brushes.add(new Entry(brush, "WorldPainter"));
            String custom = System.getProperty("brushes");
            if (custom != null)
                for (File folder : new File(custom).listFiles(File::isDirectory))
                    for (File file : folder.listFiles((directory, name) -> name.endsWith(".png")))
                        brushes.add(new Entry(new BitmapBrush(file), folder.getName()));
        }

        private static Brush bitmap(String file, String name) {
            return new BitmapBrush(WorldPainter.class.getResourceAsStream("resources/brush_" + file + ".png"), name);
        }

        @Override
        public void select(Brush brush) {
            tool.setBrush(brush);
        }

        @Override
        public void reload(Set<Path> images) {
        }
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

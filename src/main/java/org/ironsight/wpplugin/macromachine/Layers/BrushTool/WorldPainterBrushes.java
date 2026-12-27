package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.swing.ButtonGroup;
import javax.swing.JToggleButton;
import org.pepsoft.worldpainter.MainFrame;
import org.pepsoft.worldpainter.brushes.BitmapBrush;
import org.pepsoft.worldpainter.brushes.Brush;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The brushes in WorldPainter's Brushes and Custom Brushes palettes. Choosing
 * one presses its button there, so WorldPainter, its palettes and the active
 * tool agree on the brush. WorldPainter keeps the buttons private: they are
 * read by reflection.
 */
final class WorldPainterBrushes implements BrushLibrary
{
    private static final Logger LOGGER = LoggerFactory.getLogger(WorldPainterBrushes.class);
    private static final String BUILT_IN = "WorldPainter";

    @Override
    public List<Entry> brushes() {
        Object app = MainFrame.getMainFrame(); // WorldPainter's App; its class needs JIDE to compile against
        if (app == null)
            return List.of();
        try {
            var brushes = new IdentityHashMap<Object, Brush>();
            ((Map<?, ?>) read(app, "brushButtons")).forEach((brush, button) -> brushes.put(button, (Brush) brush));
            var folders = new IdentityHashMap<Object, String>();
            for (Map.Entry<?, ?> group : ((Map<?, ?>) read(app, "customBrushes")).entrySet())
                for (Object brush : (List<?>) read(group.getValue(), "brushes"))
                    folders.put(brush, (String) group.getKey());
            var entries = new ArrayList<Entry>();
            // the button group keeps the order in which the palettes were filled
            for (Object button : Collections.list(((ButtonGroup) read(app, "brushButtonGroup")).getElements())) {
                Brush brush = brushes.get(button);
                if (brush != null)
                    entries.add(new Entry(brush, folders.getOrDefault(brush, BUILT_IN)));
            }
            return entries;
        } catch (ReflectiveOperationException exception) {
            LOGGER.error("Cannot read WorldPainter's brushes", exception);
            return List.of();
        }
    }

    @Override
    public void select(Brush brush) {
        try {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) read(MainFrame.getMainFrame(), "brushButtons")).entrySet())
                if (entry.getKey() == brush)
                    ((JToggleButton) entry.getValue()).setSelected(true);
        } catch (ReflectiveOperationException exception) {
            LOGGER.error("Cannot select a WorldPainter brush", exception);
        }
    }

    @Override
    public void reload(Set<Path> images) {
        for (Entry entry : brushes())
            if (entry.brush() instanceof BitmapBrush brush)
                reload(brush, images);
    }

    /** WorldPainter reads an image once: this makes the brush read it again. */
    static void reload(BitmapBrush brush, Set<Path> images) {
        try {
            if (read(brush, "imageFile") instanceof File file && images.contains(file.toPath())) {
                clear(brush, "imageReference");
                clear(brush, "dataReference");
            }
        } catch (ReflectiveOperationException exception) {
            LOGGER.error("Cannot reload brush {}; it changes when WorldPainter starts again", brush.getName(),
                    exception);
        }
    }

    /**
     * The shorter side of the image a brush is made from, in pixels; 0 if it is not
     * made from one.
     */
    static int imageSize(Brush brush) {
        if (!(brush instanceof BitmapBrush))
            return 0;
        try {
            if (read(brush, "image") instanceof BufferedImage image) // one of WorldPainter's own
                return Math.min(image.getWidth(), image.getHeight());
            try (var in = ImageIO.createImageInputStream(read(brush, "imageFile"))) {
                if (in == null)
                    return 0; // the file is gone
                var readers = ImageIO.getImageReaders(in);
                if (!readers.hasNext())
                    return 0;
                ImageReader reader = readers.next();
                try {
                    reader.setInput(in); // reads the size, not the pixels
                    return Math.min(reader.getWidth(0), reader.getHeight(0));
                } finally {
                    reader.dispose();
                }
            }
        } catch (ReflectiveOperationException | IOException exception) {
            LOGGER.error("Cannot read the image size of brush {}", brush.getName(), exception);
            return 0;
        }
    }

    /** The image a brush is made from, or null if it cannot be read. */
    static BufferedImage image(BitmapBrush brush) {
        try {
            if (read(brush, "image") instanceof BufferedImage image) // one of WorldPainter's own
                return image;
            return ImageIO.read((File) read(brush, "imageFile"));
        } catch (ReflectiveOperationException | IOException exception) {
            LOGGER.error("Cannot read the image of brush {}", brush.getName(), exception);
            return null;
        }
    }

    private static void clear(Object owner, String name) throws ReflectiveOperationException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(owner, null);
    }

    private static Object read(Object owner, String name) throws ReflectiveOperationException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }
}

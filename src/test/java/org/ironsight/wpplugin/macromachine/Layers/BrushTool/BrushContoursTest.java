package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import java.util.Arrays;
import javax.swing.SwingUtilities;
import org.ironsight.wpplugin.macromachine.Layers.HeightBrush.HeightBrush;
import org.ironsight.wpplugin.macromachine.operations.ValueProviders.TestDimension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.pepsoft.worldpainter.DefaultPlugin;
import org.pepsoft.worldpainter.Terrain;
import org.pepsoft.worldpainter.brushes.BitmapBrush;
import org.pepsoft.worldpainter.brushes.Brush;
import org.pepsoft.worldpainter.brushes.RotatedBrush;
import org.pepsoft.worldpainter.brushes.SymmetricBrush;

class BrushContoursTest
{
    private static final int SIZE = 255;

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 4})
    void aConesLineIsACircle(int step) {
        var strengths = new char[SIZE * SIZE];
        for (int y = 0; y < SIZE; y++)
            for (int x = 0; x < SIZE; x++)
                strengths[y * SIZE + x] = (char) (65535 * Math.max(0, 1 - Math.hypot(x - 127, y - 127) / 127));
        Path2D line = BrushContours.trace(strengths, SIZE, 0.4, step);
        int points = 0;
        var point = new double[6];
        for (PathIterator i = line.getPathIterator(null); !i.isDone(); i.next(), points++) {
            i.currentSegment(point);
            assertEquals(0.6, Math.hypot(point[0], point[1]), 0.01);
        }
        assertTrue(points > 100);
    }

    @Test
    void aBrushThatEndsAbruptlyIsOutlinedAtItsEdge() {
        var strengths = new char[SIZE * SIZE];
        Arrays.fill(strengths, (char) 65535);
        var bounds = BrushContours.trace(strengths, SIZE, 0.02, 4).getBounds2D();
        assertEquals(-1, bounds.getMinX(), 0.01);
        assertEquals(1, bounds.getMaxY(), 0.01);
    }

    /**
     * On the map: lines where WorldPainter's brush has strength, none beside it.
     */
    @ParameterizedTest
    @CsvSource({"0, 0", "45, 0", "30, 1", "0, -1"})
    void theLinesOnTheMapCoverWhatTheBrushPaints(int degrees, int zoom) throws Exception {
        var view = new TestMapView(TestDimension.createDimension(new TestDimension.DimensionParams(
                new Rectangle(0, 0, 128, 128), -64, 320, 70, 1, 62, DefaultPlugin.JAVA_ANVIL_1_19, Terrain.GRASS)));
        view.setSize(900, 700);
        var tool = new HeightBrush();
        Brush brush = RotatedBrush.rotate(SymmetricBrush.LINEAR_SQUARE, degrees);
        var image = new BufferedImage(900, 700, BufferedImage.TYPE_INT_RGB);
        var without = new BufferedImage(900, 700, BufferedImage.TYPE_INT_RGB);
        SwingUtilities.invokeAndWait(() -> {
            tool.setView(view);
            tool.setBrush(brush);
            tool.setRadius(40);
            view.setZoom(zoom);
            view.moveTo(new Point(60, 60));
            setActive(tool, true);
            tool.hover(new Point(60, 60));
        });
        Rectangle drawn = new Rectangle();
        for (int tries = 0; tries < 100 && drawn.isEmpty(); tries++) { // the brush is read in the background
            Thread.sleep(20);
            var found = new Rectangle(-1, -1);
            SwingUtilities.invokeAndWait(() -> {
                tool.hover(null);
                paint(view, without);
                tool.hover(new Point(60, 60));
                paint(view, image);
                Point at = view.worldToView(60, 60);
                for (int y = 0; y < 700; y++)
                    for (int x = 0; x < 900; x++)
                        if ((x < at.x + 18 || y < at.y + 22) // the readout is right below the cursor
                                && image.getRGB(x, y) != without.getRGB(x, y))
                            found.add(x, y);
            });
            drawn = found;
        }
        SwingUtilities.invokeAndWait(() -> setActive(tool, false));
        double block = Math.pow(2, zoom);
        double reach = 40.5
                * (Math.abs(Math.cos(Math.toRadians(degrees))) + Math.abs(Math.sin(Math.toRadians(degrees)))) * block
                * 0.98; // the foot line is at 2 percent
        Point centre = view.worldToView(60, 60);
        assertEquals(centre.x + block / 2 + reach, drawn.x + drawn.width, 3, "right end");
        assertEquals(centre.x + block / 2 - reach, drawn.x, 3, "left end");
        assertEquals(centre.y + block / 2 - reach, drawn.y, 3, "upper end");
    }

    /** The image has 101 pixels: one for every block up to radius 50. */
    @Test
    void aBrushLargerThanItsImageTurnsOrangeAndWarns(@TempDir Path folder) throws Exception {
        var pixels = new BufferedImage(101, 101, BufferedImage.TYPE_USHORT_GRAY);
        var white = pixels.createGraphics();
        white.fillRect(0, 0, 101, 101);
        white.dispose();
        File file = folder.resolve("peak.png").toFile();
        ImageIO.write(pixels, "png", file);
        var view = new TestMapView(TestDimension.createDimension(new TestDimension.DimensionParams(
                new Rectangle(0, 0, 128, 128), -64, 320, 70, 1, 62, DefaultPlugin.JAVA_ANVIL_1_19, Terrain.GRASS)));
        view.setSize(900, 700);
        var tool = new HeightBrush();
        SwingUtilities.invokeAndWait(() -> {
            tool.setView(view);
            tool.setBrush(new BitmapBrush(file));
            tool.setRadius(50);
            view.moveTo(new Point(60, 60));
            setActive(tool, true);
            tool.hover(new Point(60, 60));
        });
        assertFalse(paintsOrange(view));
        assertNull(tool.sizeWarning());
        SwingUtilities.invokeAndWait(() -> tool.setRadius(51));
        assertTrue(paintsOrange(view));
        assertEquals("Brush image too small: painted detail gets blurry above radius 50", tool.sizeWarning());
        SwingUtilities.invokeAndWait(() -> {
            tool.setBrush(SymmetricBrush.COSINE_CIRCLE);
            tool.setRadius(150);
        });
        assertFalse(paintsOrange(view), "WorldPainter calculates its own brushes at any size");
        SwingUtilities.invokeAndWait(() -> setActive(tool, false));
    }

    /** Left of the cursor, where only the lines are. */
    private static boolean paintsOrange(TestMapView view) throws Exception {
        var image = new BufferedImage(900, 700, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < 15; i++) { // the brush is read and drawn in the background
            SwingUtilities.invokeAndWait(() -> paint(view, image));
            Thread.sleep(30);
        }
        for (int y = 100; y < 600; y++)
            for (int x = 200; x < 450; x++) {
                var colour = new Color(image.getRGB(x, y)); // smooth lines blend with their dark edge
                if (colour.getRed() > 150 && colour.getGreen() < colour.getRed() * 0.7
                        && colour.getBlue() < colour.getGreen())
                    return true;
            }
        return false;
    }

    /**
     * The mouse wheel: the lines have the new size at once, before they are drawn
     * anew.
     */
    @Test
    void theLinesFollowANewRadiusAtOnce() throws Exception {
        var view = new TestMapView(TestDimension.createDimension(new TestDimension.DimensionParams(
                new Rectangle(0, 0, 128, 128), -64, 320, 70, 1, 62, DefaultPlugin.JAVA_ANVIL_1_19, Terrain.GRASS)));
        view.setSize(900, 700);
        var tool = new HeightBrush();
        var image = new BufferedImage(900, 700, BufferedImage.TYPE_INT_RGB);
        var without = new BufferedImage(900, 700, BufferedImage.TYPE_INT_RGB);
        SwingUtilities.invokeAndWait(() -> {
            tool.setView(view);
            tool.setBrush(SymmetricBrush.LINEAR_SQUARE);
            tool.setRadius(40);
            view.moveTo(new Point(60, 60));
            setActive(tool, true);
            tool.clearMessage();
            tool.hover(new Point(60, 60));
        });
        for (int i = 0; i < 20; i++) { // read and draw the brush
            SwingUtilities.invokeAndWait(() -> paint(view, image));
            Thread.sleep(20);
        }
        SwingUtilities.invokeAndWait(() -> {
            tool.setRadius(80);
            tool.hover(null);
            paint(view, without);
            tool.hover(new Point(60, 60));
            paint(view, image);
            setActive(tool, false);
        });
        int middle = view.worldToView(60, 60).y - 20, left = 200;
        while (image.getRGB(left, middle) == without.getRGB(left, middle))
            left++;
        assertEquals(view.worldToView(60, 60).x - 80, left, 4);
    }

    private static void paint(TestMapView view, BufferedImage image) {
        var g = image.createGraphics();
        g.setColor(Color.GREEN);
        g.fillRect(0, 0, 900, 700);
        view.getComponent(0).paint(g);
        g.dispose();
    }

    private static void setActive(HeightBrush tool, boolean active) {
        try {
            tool.setActive(active);
        } catch (Exception exception) {
            throw new AssertionError(exception);
        }
    }
}

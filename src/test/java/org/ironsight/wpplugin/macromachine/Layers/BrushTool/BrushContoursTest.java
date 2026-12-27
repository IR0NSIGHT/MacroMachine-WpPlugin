package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import java.util.Arrays;
import javax.swing.AbstractButton;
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
        assertEquals("Detail: 1.0 pixels per block", tool.detailText());
        SwingUtilities.invokeAndWait(() -> tool.setRadius(25));
        assertEquals("Detail: 2.0 pixels per block", tool.detailText());
        SwingUtilities.invokeAndWait(() -> tool.setRadius(101));
        assertEquals("Detail: 0.50 pixels per block", tool.detailText());
        SwingUtilities.invokeAndWait(() -> tool.setRadius(51));
        assertEquals("Detail: 0.98 pixels per block", tool.detailText());
        assertTrue(paintsOrange(view));
        assertEquals("Brush image too small: painted detail gets blurry above radius 50", tool.sizeWarning());
        SwingUtilities.invokeAndWait(() -> {
            tool.setBrush(SymmetricBrush.COSINE_CIRCLE);
            tool.setRadius(150);
        });
        assertFalse(paintsOrange(view), "WorldPainter calculates its own brushes at any size");
        assertNull(tool.detailText(), "no image");
        SwingUtilities.invokeAndWait(() -> setActive(tool, false));
    }

    /**
     * A brush is always an odd number of blocks wide: 1001 for 1000 pixels is still
     * one to one.
     */
    @Test
    void anImageWithAnEvenSizeIsSharpAtHalfOfIt(@TempDir Path folder) throws Exception {
        File file = folder.resolve("even.png").toFile();
        ImageIO.write(new BufferedImage(1000, 1000, BufferedImage.TYPE_USHORT_GRAY), "png", file);
        var tool = new HeightBrush();
        SwingUtilities.invokeAndWait(() -> {
            tool.setBrush(new BitmapBrush(file));
            tool.setRadius(500);
        });
        for (int i = 0; i < 100 && tool.detailText() == null; i++) { // read in the background
            Thread.sleep(20);
            SwingUtilities.invokeAndWait(tool::detailText);
        }
        assertEquals("Detail: 1.0 pixels per block", tool.detailText());
        assertNull(tool.sizeWarning());
        SwingUtilities.invokeAndWait(() -> tool.setRadius(501));
        assertEquals("Detail: 0.99 pixels per block", tool.detailText());
        assertEquals("Brush image too small: painted detail gets blurry above radius 500", tool.sizeWarning());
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
     * A lopsided brush, turned and stretched: Apply raises what the lines show.
     */
    @ParameterizedTest
    @CsvSource({"0, 0", "40, 0", "-65, 0", "40, 25", "110, -30"})
    void applyRaisesWhatTheLinesOfAPlacedMountainShow(int turned, int brushRotation, @TempDir Path folder)
            throws Exception {
        var pixels = new BufferedImage(201, 201, BufferedImage.TYPE_USHORT_GRAY);
        var g = pixels.createGraphics();
        g.setColor(Color.WHITE);
        g.fillPolygon(new int[]{20, 190, 60}, new int[]{15, 60, 170}, 3); // no symmetry at all
        g.dispose();
        File file = folder.resolve("lopsided.png").toFile();
        ImageIO.write(pixels, "png", file);
        var dimension = TestDimension.createDimension(new TestDimension.DimensionParams(new Rectangle(0, 0, 256, 256),
                -64, 320, 70, 1, 62, DefaultPlugin.JAVA_ANVIL_1_19, Terrain.GRASS));
        var view = new TestMapView(dimension);
        view.setSize(900, 900);
        var tool = new HeightBrush();
        SwingUtilities.invokeAndWait(() -> {
            tool.setView(view);
            tool.setBrush(RotatedBrush.rotate(new BitmapBrush(file), brushRotation));
            tool.setRadius(40);
            view.moveTo(new Point(128, 128));
            setActive(tool, true);
            chooseMode(tool, "Place mountain");
        });
        SwingUtilities.invokeAndWait(() -> {
        }); // the view settles on its new size
        Point at = view.worldToView(128, 128);
        drag(view, at.x, at.y, at.x, at.y);
        // the box starts turned as the brush: its rotate handle above, its right handle
        // beside it
        double own = Math.toRadians(brushRotation), handle = 40.5 + 28;
        double by = Math.toRadians(turned); // counter-clockwise
        drag(view, at.x + handle * Math.sin(own), at.y - handle * Math.cos(own), at.x + handle * Math.sin(own - by),
                at.y - handle * Math.cos(own - by));
        double angle = own - by;
        drag(view, at.x + 40.5 * Math.cos(angle), at.y + 40.5 * Math.sin(angle), at.x + 81 * Math.cos(angle),
                at.y + 81 * Math.sin(angle));
        Rectangle lines = linesOf(tool, view);
        SwingUtilities.invokeAndWait(() -> key(tool, view, KeyEvent.VK_ENTER));
        var raised = new Rectangle(-1, -1);
        for (int y = 0; y < 256; y++)
            for (int x = 0; x < 256; x++)
                if (dimension.getHeightAt(x, y) > 72)
                    raised.add(view.worldToView(x, y));
        SwingUtilities.invokeAndWait(() -> setActive(tool, false));
        assertTrue(raised.width > 60, "raised: " + raised);
        assertEquals(raised.getMinX(), lines.getMinX(), 4, "left");
        assertEquals(raised.getMaxX(), lines.getMaxX(), 4, "right");
        assertEquals(raised.getMinY(), lines.getMinY(), 4, "top");
        assertEquals(raised.getMaxY(), lines.getMaxY(), 4, "bottom");
    }

    /**
     * WorldPainter's listener for dragging the map comes first and changes the
     * event to screen coordinates.
     */
    @Test
    void theLinesStayAtTheMouseWhileTheMapIsDragged() throws Exception {
        var view = new TestMapView(TestDimension.createDimension(new TestDimension.DimensionParams(
                new Rectangle(0, 0, 128, 128), -64, 320, 70, 1, 62, DefaultPlugin.JAVA_ANVIL_1_19, Terrain.GRASS)));
        view.setSize(900, 900);
        view.addMouseMotionListener(new MouseAdapter() {
            private Point previous;

            @Override
            public void mouseDragged(MouseEvent event) { // as WorldPainter's ScrollController
                event.translatePoint(250, 120);
                if (previous != null)
                    view.moveBy(previous.x - event.getX(), previous.y - event.getY());
                previous = event.getPoint();
            }
        });
        var tool = new HeightBrush();
        SwingUtilities.invokeAndWait(() -> {
            tool.setView(view);
            tool.setBrush(SymmetricBrush.LINEAR_CIRCLE);
            tool.setRadius(40);
            view.moveTo(new Point(60, 60));
            setActive(tool, true);
            tool.clearMessage();
            view.showAt(new Point(250, 120));
            for (int x : new int[]{400, 430, 450})
                view.dispatchEvent(new MouseEvent(view, MouseEvent.MOUSE_DRAGGED, 0, InputEvent.BUTTON2_DOWN_MASK, x,
                        500, 0, false, MouseEvent.NOBUTTON));
            view.showAt(null); // nothing paints it but the test
        });
        Rectangle lines = linesOf(tool, view);
        SwingUtilities.invokeAndWait(() -> setActive(tool, false));
        assertEquals(450, lines.getCenterX(), 3);
        assertEquals(500, lines.getCenterY(), 3);
    }

    /** What C hides. */
    private static Rectangle linesOf(HeightBrush tool, TestMapView view) throws Exception {
        var with = new BufferedImage(900, 900, BufferedImage.TYPE_INT_RGB);
        var without = new BufferedImage(900, 900, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < 20; i++) { // the brush is read and drawn in the background
            SwingUtilities.invokeAndWait(() -> paint(view, with));
            Thread.sleep(25);
        }
        SwingUtilities.invokeAndWait(() -> { // both at one moment: the tool's name is still flying to its corner
            paint(view, with);
            tool.setContour(false);
            paint(view, without);
        });
        var lines = new Rectangle(-1, -1);
        for (int y = 200; y < 900; y++) // below the toolbar and the help
            for (int x = 200; x < 900; x++)
                if (with.getRGB(x, y) != without.getRGB(x, y))
                    lines.add(x, y);
        return lines;
    }

    private static void chooseMode(HeightBrush tool, String title) {
        for (var item : tool.modeMenu().getComponents())
            if (item instanceof AbstractButton button && button.getText().equals(title))
                button.doClick(0);
        tool.clearMessage();
    }

    private static void key(HeightBrush tool, TestMapView view, int code) {
        assertTrue(
                tool.dispatchKeyEvent(new KeyEvent(view, KeyEvent.KEY_PRESSED, 0, 0, code, KeyEvent.CHAR_UNDEFINED)));
    }

    private static void drag(TestMapView view, double fromX, double fromY, double toX, double toY) throws Exception {
        for (double[] step : new double[][]{{MouseEvent.MOUSE_PRESSED, fromX, fromY},
                {MouseEvent.MOUSE_DRAGGED, (fromX + toX) / 2, (fromY + toY) / 2}, {MouseEvent.MOUSE_DRAGGED, toX, toY},
                {MouseEvent.MOUSE_RELEASED, toX, toY}})
            SwingUtilities.invokeAndWait(() -> view.dispatchEvent(new MouseEvent(view, (int) step[0], 0,
                    step[0] == MouseEvent.MOUSE_RELEASED ? 0 : InputEvent.BUTTON1_DOWN_MASK, (int) Math.round(step[1]),
                    (int) Math.round(step[2]), 1, false, MouseEvent.BUTTON1)));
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

    /** Zoomed in, the lines are larger than the image that is kept of them. */
    @Test
    void largeLinesAreEnlargedToTheirPlace() throws Exception {
        var view = new TestMapView(TestDimension.createDimension(new TestDimension.DimensionParams(
                new Rectangle(0, 0, 128, 128), -64, 320, 70, 1, 62, DefaultPlugin.JAVA_ANVIL_1_19, Terrain.GRASS)));
        view.setSize(2800, 2800);
        var tool = new HeightBrush();
        var image = new BufferedImage(2800, 2800, BufferedImage.TYPE_INT_RGB);
        var without = new BufferedImage(2800, 2800, BufferedImage.TYPE_INT_RGB);
        SwingUtilities.invokeAndWait(() -> {
            tool.setView(view);
            tool.setBrush(SymmetricBrush.LINEAR_SQUARE);
            tool.setRadius(40);
            view.setZoom(5); // 32 pixels per block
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
            tool.hover(null);
            paint(view, without);
            setActive(tool, false);
        });
        int middle = view.worldToView(60, 60).y - 100, left = 0;
        while (image.getRGB(left, middle) == without.getRGB(left, middle))
            left++;
        // the foot line is at 2 percent
        assertEquals(view.worldToView(60, 60).x + 16 - 40.5 * 32 * 0.98, left, 8);
    }

    private static void paint(TestMapView view, BufferedImage image) {
        var g = image.createGraphics();
        g.setColor(Color.GREEN);
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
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

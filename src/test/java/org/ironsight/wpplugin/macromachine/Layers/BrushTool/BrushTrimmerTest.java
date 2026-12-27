package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.awt.Color;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.pepsoft.worldpainter.brushes.BitmapBrush;

class BrushTrimmerTest
{
    @TempDir
    private Path config;
    private Path folder, backup;

    @BeforeEach
    void setUp() throws IOException {
        folder = Files.createDirectories(config.resolve("brushes"));
        backup = config.resolve("backup");
    }

    private Path brush(String name, int width, int height, int type, Rectangle content) throws IOException {
        var image = new BufferedImage(width, height, type);
        var g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fill(content);
        g.setColor(Color.GRAY);
        g.fillRect(content.x, content.y, content.width / 2, content.height / 2);
        g.dispose();
        Path file = folder.resolve(name);
        Files.createDirectories(file.getParent());
        ImageIO.write(image, "png", file.toFile());
        return file;
    }

    /**
     * The formats of real brushes: 8 and 16 bit grey, colour, transparency, a
     * palette.
     */
    @ParameterizedTest
    @ValueSource(ints = {BufferedImage.TYPE_BYTE_GRAY, BufferedImage.TYPE_USHORT_GRAY, BufferedImage.TYPE_INT_RGB,
            BufferedImage.TYPE_4BYTE_ABGR, BufferedImage.TYPE_BYTE_INDEXED})
    void cutsTheEdgesAndKeepsEveryPixelLeft(int type) throws IOException {
        Path file = brush("Peaks/peak.png", 200, 200, type, new Rectangle(30, 50, 80, 80));
        byte[] original = Files.readAllBytes(file);
        BufferedImage before = ImageIO.read(file.toFile());
        BrushTrimmer.Trim trim = BrushTrimmer.plan(file);
        assertEquals(new Rectangle(30, 50, 80, 80), trim.keep());
        assertEquals(2.5, trim.larger(), 0.01);
        BrushTrimmer.apply(trim, folder, backup);
        BufferedImage after = ImageIO.read(file.toFile());
        assertEquals(80, after.getWidth());
        assertEquals(before.getColorModel(), after.getColorModel());
        assertArrayEquals(before.getRaster().getPixels(30, 50, 80, 80, (int[]) null),
                after.getRaster().getPixels(0, 0, 80, 80, (int[]) null));
        assertArrayEquals(original, Files.readAllBytes(backup.resolve("Peaks/peak.png")), "the backup");
        assertEquals(List.of(file), BrushTrimmer.images(folder), "nothing else is left in the folder");
        assertNull(BrushTrimmer.plan(file), "a second time there is nothing to cut");
    }

    /**
     * WorldPainter stretches images to a square: a rectangle would paint another
     * shape.
     */
    @Test
    void aBrushLongerThanWideKeepsItsShape() throws IOException {
        Path file = brush("ridge.png", 200, 200, BufferedImage.TYPE_USHORT_GRAY, new Rectangle(80, 40, 20, 100));
        assertEquals(new Rectangle(40, 40, 100, 100), BrushTrimmer.plan(file).keep());
        Path atTheEdge = brush("edge.png", 200, 200, BufferedImage.TYPE_USHORT_GRAY, new Rectangle(0, 40, 20, 100));
        assertEquals(new Rectangle(0, 40, 100, 100), BrushTrimmer.plan(atTheEdge).keep(), "inside the image");
        Path stretched = brush("stretched.png", 400, 200, BufferedImage.TYPE_USHORT_GRAY,
                new Rectangle(100, 50, 200, 80));
        assertEquals(new Rectangle(100, 40, 200, 100), BrushTrimmer.plan(stretched).keep(), "the same proportions");
    }

    @Test
    void leavesARiverFromEdgeToEdgeAndAnEmptyImage() throws IOException {
        assertNull(BrushTrimmer
                .plan(brush("river.png", 200, 200, BufferedImage.TYPE_USHORT_GRAY, new Rectangle(90, 0, 20, 200))));
        assertNull(BrushTrimmer.plan(brush("empty.png", 50, 50, BufferedImage.TYPE_BYTE_GRAY, new Rectangle())));
    }

    @Test
    void takesPngBrushesButNotThePalettesIcon() throws IOException {
        Path peak = brush("Peaks/Peak.PNG", 9, 9, BufferedImage.TYPE_BYTE_GRAY, new Rectangle(3, 3, 3, 3));
        brush("Peaks/icon.png", 9, 9, BufferedImage.TYPE_BYTE_GRAY, new Rectangle(3, 3, 3, 3));
        Files.writeString(folder.resolve("Peaks/readme.txt"), "by someone");
        assertEquals(List.of(peak), BrushTrimmer.images(folder));
    }

    @Test
    void aFileThatCannotBeBackedUpStaysAsItIs() throws IOException {
        Path file = brush("peak.png", 200, 200, BufferedImage.TYPE_USHORT_GRAY, new Rectangle(50, 50, 80, 80));
        byte[] original = Files.readAllBytes(file);
        Files.writeString(backup, "a file where the folder should be");
        BrushTrimmer.Trim trim = BrushTrimmer.plan(file);
        assertThrows(IOException.class, () -> BrushTrimmer.apply(trim, folder, backup));
        assertArrayEquals(original, Files.readAllBytes(file));
        try (var files = Files.list(folder)) {
            assertEquals(1, files.count());
        }
    }

    /**
     * WorldPainter keeps an image it has read; the brush must paint the new one
     * without a restart.
     */
    @Test
    void aReloadedBrushFillsItsRadius() throws IOException {
        Path file = brush("peak.png", 200, 200, BufferedImage.TYPE_USHORT_GRAY, new Rectangle(75, 75, 50, 50));
        var brush = new BitmapBrush(file.toFile());
        brush.setRadius(20);
        assertEquals(0f, brush.getFullStrength(18, 18));
        BrushTrimmer.apply(BrushTrimmer.plan(file), folder, backup);
        assertEquals(0f, brush.getFullStrength(18, 18), "WorldPainter does not notice");
        WorldPainterBrushes.reload(brush, Set.of(file));
        assertEquals(1f, brush.getFullStrength(18, 18));
    }

    @Test
    void aBrushWhoseFileIsGoneHasNoImageSize() throws IOException {
        Path file = brush("peak.png", 200, 100, BufferedImage.TYPE_USHORT_GRAY, new Rectangle(75, 25, 50, 50));
        var brush = new BitmapBrush(file.toFile());
        assertEquals(100, WorldPainterBrushes.imageSize(brush));
        Files.delete(file);
        assertEquals(0, WorldPainterBrushes.imageSize(brush));
    }
}

package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.image.IndexColorModel;
import java.awt.image.Raster;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import javax.imageio.ImageIO;

/**
 * Cuts empty edges off the image files of custom brushes, so a brush fills its
 * radius. WorldPainter stretches every image to a square; what is cut therefore
 * keeps the image's proportions, or the brush would change its shape. A brush
 * longer than wide keeps some empty edge at its long sides.
 */
final class BrushTrimmer
{
    /**
     * @param keep
     *            the part of the image that stays
     * @param larger
     *            how much larger the brush gets at the same radius, over 1
     */
    record Trim(Path file, Rectangle keep, double larger) {
    }

    private BrushTrimmer() {
    }

    /**
     * PNG files in the folder and its sub folders; other formats lose quality or
     * cannot be written.
     */
    static List<Path> images(Path folder) throws IOException {
        if (!Files.isDirectory(folder))
            return List.of();
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(Files::isRegularFile).filter(file -> {
                String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
                return name.endsWith(".png") && !name.equals("icon.png"); // WorldPainter's icon of a palette
            }).sorted().toList();
        }
    }

    /** What to cut off an image, or null for nothing. */
    static Trim plan(Path file) throws IOException {
        BufferedImage image = read(file);
        int width = image.getWidth(), height = image.getHeight();
        Rectangle content = content(image);
        if (content == null)
            return null; // empty altogether
        // whichever side needs more of its length decides for both
        double part = Math.max((double) content.width / width, (double) content.height / height);
        int keepWidth = Math.clamp(Math.round(part * width), content.width, width);
        int keepHeight = Math.clamp(Math.round(part * height), content.height, height);
        if (keepWidth == width && keepHeight == height)
            return null;
        var keep = new Rectangle(start(content.x, content.width, keepWidth, width),
                start(content.y, content.height, keepHeight, height), keepWidth, keepHeight);
        return new Trim(file, keep, 1 / part);
    }

    /** Around the middle of the content, but inside the image. */
    private static int start(int content, int contentLength, int keep, int length) {
        return Math.clamp(content - (keep - contentLength) / 2, 0, length - keep);
    }

    /**
     * Replaces the file by its trimmed image, after copying it to {@code backup}.
     * If anything fails, the file stays as it is.
     */
    static void apply(Trim trim, Path folder, Path backup) throws IOException {
        BufferedImage image = read(trim.file);
        Rectangle keep = trim.keep;
        BufferedImage part = image.getSubimage(keep.x, keep.y, keep.width, keep.height);
        // not named like an image: WorldPainter would load it as a brush
        Path trimmed = trim.file.resolveSibling(trim.file.getFileName() + ".trimmed");
        try {
            if (!ImageIO.write(part, "png", trimmed.toFile()) || !same(part, read(trimmed)))
                throw new IOException("The trimmed image differs: " + trim.file);
            Path copy = backup.resolve(folder.relativize(trim.file));
            Files.createDirectories(copy.getParent());
            Files.copy(trim.file, copy, StandardCopyOption.COPY_ATTRIBUTES);
            Files.move(trimmed, trim.file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(trimmed);
        }
    }

    private static BufferedImage read(Path file) throws IOException {
        BufferedImage image = ImageIO.read(file.toFile());
        if (image == null)
            throw new IOException("Not an image: " + file);
        return image;
    }

    private static boolean same(BufferedImage a, BufferedImage b) {
        if (a.getWidth() != b.getWidth() || a.getHeight() != b.getHeight()
                || !a.getColorModel().equals(b.getColorModel()))
            return false;
        int[] rowA = null, rowB = null;
        for (int y = 0; y < a.getHeight(); y++) {
            rowA = a.getRaster().getPixels(0, y, a.getWidth(), 1, rowA);
            rowB = b.getRaster().getPixels(0, y, b.getWidth(), 1, rowB);
            if (!Arrays.equals(rowA, rowB))
                return false;
        }
        return true;
    }

    /** The smallest rectangle with everything that is not zero, or null. */
    private static Rectangle content(BufferedImage image) {
        Raster raster = image.getRaster();
        int width = image.getWidth(), bands = raster.getNumBands();
        var colours = image.getColorModel() instanceof IndexColorModel indexed ? indexed : null;
        boolean alpha = image.getColorModel().hasAlpha();
        int left = width, right = -1, top = -1, bottom = -1;
        int[] row = null;
        for (int y = 0; y < image.getHeight(); y++) {
            row = raster.getPixels(0, y, width, 1, row);
            int first = 0, last = width - 1;
            while (first < width && isZero(row, first * bands, bands, alpha, colours))
                first++;
            if (first == width)
                continue;
            while (isZero(row, last * bands, bands, alpha, colours))
                last--;
            left = Math.min(left, first);
            right = Math.max(right, last);
            if (top < 0)
                top = y;
            bottom = y;
        }
        return top < 0 ? null : new Rectangle(left, top, right - left + 1, bottom - top + 1);
    }

    /** Black or transparent: the brush has no strength there. */
    private static boolean isZero(int[] row, int at, int bands, boolean alpha, IndexColorModel colours) {
        if (colours != null)
            return colours.getAlpha(row[at]) == 0 || (colours.getRGB(row[at]) & 0xFFFFFF) == 0;
        if (alpha && row[at + bands - 1] == 0)
            return true;
        for (int band = 0; band < (alpha ? bands - 1 : bands); band++)
            if (row[at + band] != 0)
                return false;
        return true;
    }
}

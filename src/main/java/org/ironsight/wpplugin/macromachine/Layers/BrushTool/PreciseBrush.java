package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.IntStream;
import org.pepsoft.worldpainter.brushes.AbstractBrush;
import org.pepsoft.worldpainter.brushes.BitmapBrush;
import org.pepsoft.worldpainter.brushes.Brush;
import org.pepsoft.worldpainter.brushes.BrushShape;
import org.pepsoft.worldpainter.brushes.RotatedBrush;

/**
 * A custom or rotated brush without steps. WorldPainter keeps their strengths
 * in 8 bits, whatever the image has: 1000 blocks high that is a step of 4
 * blocks. This one interpolates the image's own values (as WorldPainter,
 * bicubic) without rounding them.
 * <p>
 * The strengths are calculated when the first one is read at a radius, so the
 * mouse wheel skips the sizes in between.
 */
public final class PreciseBrush extends AbstractBrush
{
    /** An image's strengths, 0 to 65535, row by row. */
    private record Pixels(char[] strengths, int width, int height) {
        static Pixels of(BufferedImage image) {
            int width = image.getWidth(), height = image.getHeight();
            var strengths = new char[width * height];
            boolean exact = image.getType() == BufferedImage.TYPE_USHORT_GRAY;
            BufferedImage gray = image;
            if (!exact) { // 8 bits: the gray WorldPainter makes of colours and transparency
                gray = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
                var g = gray.createGraphics();
                g.drawImage(image, 0, 0, null);
                g.dispose();
            }
            var row = new int[width];
            for (int y = 0; y < height; y++) {
                gray.getRaster().getSamples(0, y, width, 1, 0, row);
                for (int x = 0; x < width; x++)
                    strengths[y * width + x] = (char) (exact ? row[x] : row[x] * 257);
            }
            return new Pixels(strengths, width, height);
        }

        /** The strengths of a brush that is not an image. */
        static Pixels of(Brush brush, int radius) {
            Brush copy = brush.clone(); // WorldPainter's other tools use the original
            copy.setRadius(radius);
            int size = 2 * radius + 1;
            var strengths = new char[size * size];
            for (int y = 0; y < size; y++)
                for (int x = 0; x < size; x++)
                    strengths[y * size + x] = (char) Math
                            .round(Math.clamp(copy.getFullStrength(x - radius, y - radius), 0f, 1f) * 65535);
            return new Pixels(strengths, size, size);
        }
    }

    /** The images read last; reading one takes up to a quarter of a second. */
    private static final Map<Brush, Pixels> IMAGES = new LinkedHashMap<>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Brush, Pixels> eldest) {
            return size() > 4;
        }
    };

    private final Brush upright;
    private final int degrees;
    private int radius;
    private float level;
    /** 0 to 1 for {@link #calculated}, {@code 2 * reach + 1} wide and high. */
    private float[] strengths;
    private int calculated = -1, reach;

    private PreciseBrush(Brush upright, int degrees, int radius, float level) {
        super(upright.getName());
        this.upright = upright;
        this.degrees = degrees;
        this.radius = radius;
        this.level = level;
    }

    /**
     * WorldPainter's brush without steps; the brush itself if it has none, as the
     * round and square ones it calculates.
     */
    static Brush of(Brush brush) {
        return switch (brush) {
            case RotatedBrush turned ->
                new PreciseBrush(turned.getBrush(), turned.getDegrees(), turned.getRadius(), turned.getLevel());
            case BitmapBrush image -> new PreciseBrush(image, 0, image.getRadius(), image.getLevel());
            case null, default -> brush;
        };
    }

    /** One to read at any radius while the tool goes on using the original. */
    public static Brush copyOf(Brush brush) {
        Brush precise = of(brush);
        return precise == brush ? brush.clone() : precise;
    }

    /** Image files changed. */
    static void forgetImages() {
        synchronized (IMAGES) {
            IMAGES.clear();
        }
    }

    /** Its image file changed. */
    void forgetImage() {
        strengths = null;
        calculated = -1;
    }

    /** WorldPainter's brush without the rotation. */
    Brush upright() {
        return upright;
    }

    /** Clockwise. */
    int degrees() {
        return degrees;
    }

    // ---- strengths ----

    private Pixels pixels() {
        if (upright instanceof BitmapBrush brush) {
            synchronized (IMAGES) {
                Pixels known = IMAGES.get(brush);
                if (known != null)
                    return known;
            }
            BufferedImage image = WorldPainterBrushes.image(brush);
            if (image != null) {
                Pixels read = Pixels.of(image);
                synchronized (IMAGES) {
                    IMAGES.put(brush, read);
                }
                return read;
            }
        }
        return Pixels.of(upright, radius);
    }

    private void calculate() {
        if (calculated == radius)
            return;
        Pixels pixels = pixels();
        double cos = Math.cos(Math.toRadians(degrees)), sin = Math.sin(Math.toRadians(degrees)), half = radius + 0.5;
        reach = (int) Math.ceil(half * (Math.abs(cos) + Math.abs(sin)) - 0.5 - 1e-6);
        int size = 2 * reach + 1;
        strengths = new float[size * size];
        if (degrees == 0)
            scale(pixels, size);
        else
            IntStream.range(0, size).parallel().forEach(row -> {
                for (int column = 0; column < size; column++) {
                    int x = column - reach, y = row - reach;
                    double across = cos * x + sin * y, down = cos * y - sin * x;
                    if (Math.abs(across) <= half + 1e-6 && Math.abs(down) <= half + 1e-6)
                        strengths[row * size + column] = at(pixels, (across + half) * pixels.width / (2 * half) - 0.5,
                                (down + half) * pixels.height / (2 * half) - 0.5);
                }
            });
        calculated = radius;
    }

    /** Upright: first the columns, then the rows. */
    private void scale(Pixels pixels, int size) {
        int width = pixels.width, height = pixels.height;
        var columns = new float[height * size];
        double pixelsPerColumn = (double) width / size, pixelsPerRow = (double) height / size;
        var weights = new float[size][];
        for (int column = 0; column < size; column++)
            weights[column] = weights((column + 0.5) * pixelsPerColumn - 0.5);
        IntStream.range(0, height).parallel().forEach(y -> {
            for (int column = 0; column < size; column++) {
                int left = (int) Math.floor((column + 0.5) * pixelsPerColumn - 0.5) - 1;
                float sum = 0;
                for (int i = 0; i < 4; i++)
                    sum += weights[column][i] * pixels.strengths[y * width + Math.clamp(left + i, 0, width - 1)];
                columns[y * size + column] = sum;
            }
        });
        IntStream.range(0, size).parallel().forEach(row -> {
            double y = (row + 0.5) * pixelsPerRow - 0.5;
            int top = (int) Math.floor(y) - 1;
            float[] rowWeights = weights(y);
            for (int column = 0; column < size; column++) {
                float sum = 0;
                for (int i = 0; i < 4; i++)
                    sum += rowWeights[i] * columns[Math.clamp(top + i, 0, height - 1) * size + column];
                strengths[row * size + column] = Math.clamp(sum / 65535, 0f, 1f);
            }
        });
    }

    /** Between the pixels; 0, 0 is the middle of the first one. */
    private static float at(Pixels pixels, double x, double y) {
        int left = (int) Math.floor(x) - 1, top = (int) Math.floor(y) - 1;
        float[] across = weights(x), down = weights(y);
        float sum = 0;
        for (int j = 0; j < 4; j++) {
            int row = Math.clamp(top + j, 0, pixels.height - 1) * pixels.width;
            float line = 0;
            for (int i = 0; i < 4; i++)
                line += across[i] * pixels.strengths[row + Math.clamp(left + i, 0, pixels.width - 1)];
            sum += down[j] * line;
        }
        return Math.clamp(sum / 65535, 0f, 1f);
    }

    /** Of the 4 pixels around a point, bicubic as in Java's images. */
    private static float[] weights(double at) {
        double t = at - Math.floor(at), t2 = t * t, t3 = t2 * t;
        return new float[]{(float) (-t3 / 2 + t2 - t / 2), (float) (1.5 * t3 - 2.5 * t2 + 1),
                (float) (-1.5 * t3 + 2 * t2 + t / 2), (float) (t3 / 2 - t2 / 2)};
    }

    // ---- Brush ----

    @Override
    public float getFullStrength(int dx, int dy) {
        calculate();
        return Math.abs(dx) > reach || Math.abs(dy) > reach
                ? 0
                : strengths[(dy + reach) * (2 * reach + 1) + dx + reach];
    }

    @Override
    public float getStrength(int dx, int dy) {
        return level * getFullStrength(dx, dy);
    }

    @Override
    public int getEffectiveRadius() {
        calculate();
        return reach;
    }

    @Override
    public int getRadius() {
        return radius;
    }

    @Override
    public void setRadius(int radius) {
        this.radius = radius;
    }

    @Override
    public float getLevel() {
        return level;
    }

    @Override
    public void setLevel(float level) {
        this.level = level;
    }

    @Override
    public BrushShape getBrushShape() {
        return upright.getBrushShape();
    }
}

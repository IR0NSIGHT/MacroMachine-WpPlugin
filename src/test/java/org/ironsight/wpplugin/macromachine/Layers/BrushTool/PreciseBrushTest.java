package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.pepsoft.worldpainter.brushes.BitmapBrush;
import org.pepsoft.worldpainter.brushes.Brush;
import org.pepsoft.worldpainter.brushes.RotatedBrush;
import org.pepsoft.worldpainter.brushes.SymmetricBrush;

/** The brush tools' own reading of brush images, against WorldPainter's. */
class PreciseBrushTest
{
    @TempDir
    Path folder;

    /** A lopsided hill, 100 by 100 pixels, bright to its edges. */
    private BitmapBrush hill(int type) throws Exception {
        var image = new BufferedImage(100, 100, type);
        for (int y = 0; y < 100; y++)
            for (int x = 0; x < 100; x++) {
                double strength = 0.2 + 0.7 * Math.exp(-((x - 35) * (x - 35) + (y - 60) * (y - 60)) / 900.0);
                if (type == BufferedImage.TYPE_USHORT_GRAY)
                    image.getRaster().setSample(x, y, 0, (int) (strength * 65535));
                else if (type == BufferedImage.TYPE_BYTE_GRAY)
                    image.getRaster().setSample(x, y, 0, (int) (strength * 255));
                else // colours, half transparent where it can be
                    image.setRGB(x, y, 0xC0000000 | (int) (strength * 255) * 0x010101);
            }
        File file = folder.resolve("hill" + type + ".png").toFile();
        ImageIO.write(image, "png", file);
        return new BitmapBrush(file);
    }

    @ParameterizedTest
    @CsvSource({"11, 10", "11, 50", "11, 300", "10, 10", "10, 300", "5, 50", "6, 50", "6, 300"})
    void itHasTheShapeWorldPaintersBrushHas(int imageType, int radius) throws Exception {
        BitmapBrush theirs = hill(imageType);
        Brush ours = PreciseBrush.copyOf(theirs);
        theirs.setRadius(radius);
        ours.setRadius(radius);
        assertEquals(radius, ours.getEffectiveRadius());
        double worst = 0;
        for (int y = -radius; y <= radius; y++)
            for (int x = -radius; x <= radius; x++)
                worst = Math.max(worst, Math.abs(theirs.getFullStrength(x, y) - ours.getFullStrength(x, y)));
        assertTrue(worst < 3 / 255.0, "off by " + worst * 255 + " of 255");
    }

    @ParameterizedTest
    @CsvSource({"30, 60", "90, 60", "-135, 41", "180, 60"})
    void itTurnsAsWorldPaintersBrush(int degrees, int radius) throws Exception {
        for (Brush upright : new Brush[]{hill(BufferedImage.TYPE_USHORT_GRAY), SymmetricBrush.LINEAR_SQUARE.clone()}) {
            upright.setRadius(radius);
            Brush theirs = RotatedBrush.rotate(upright, degrees);
            Brush ours = PreciseBrush.of(theirs);
            assertEquals(theirs.getEffectiveRadius(), ours.getEffectiveRadius(), 1);
            double difference = 0;
            for (int y = -radius / 2; y <= radius / 2; y++) // inside it however it is turned
                for (int x = -radius / 2; x <= radius / 2; x++)
                    difference = Math.max(difference,
                            Math.abs(theirs.getFullStrength(x, y) - ours.getFullStrength(x, y)));
            // WorldPainter's may be half a block off
            assertTrue(difference < 0.07, upright.getName() + " off by " + difference);
        }
    }

    @ParameterizedTest
    @CsvSource({"0, 11", "0, 10", "25, 11"})
    void aSmallImageGetsNoStepsWhenItIsEnlarged(int degrees, int imageType) throws Exception {
        Brush brush = PreciseBrush.copyOf(RotatedBrush.rotate(hill(imageType), degrees));
        brush.setRadius(500);
        int flat = 0;
        float steepest = 0;
        for (int x = -300; x < 100; x++) {
            float step = Math.abs(brush.getFullStrength(x + 1, 0) - brush.getFullStrength(x, 0));
            steepest = Math.max(steepest, step);
            if (step == 0)
                flat++;
        }
        assertTrue(steepest < 0.6 / 255, "a step of " + steepest * 255 + " of 255");
        assertTrue(flat < 40, flat + " of 400 positions as high as their neighbour");
    }

    @Test
    void levelAndOutside() throws Exception {
        Brush brush = PreciseBrush.copyOf(hill(BufferedImage.TYPE_USHORT_GRAY));
        brush.setRadius(20);
        brush.setLevel(0.5f);
        assertEquals(brush.getFullStrength(3, 4) / 2, brush.getStrength(3, 4), 1e-6f);
        assertEquals(0, brush.getFullStrength(21, 0));
    }
}

package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.function.IntBinaryOperator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class BrushMountainTest
{
    private static final int SIZE = 255, WIDTH = 400;

    private static BufferedImage render(IntBinaryOperator strength, int degrees, int peak) {
        var strengths = new char[SIZE * SIZE];
        for (int y = 0; y < SIZE; y++)
            for (int x = 0; x < SIZE; x++)
                strengths[y * SIZE + x] = (char) strength.applyAsInt(x - SIZE / 2, y - SIZE / 2);
        return BrushMountain.render(strengths, SIZE, WIDTH, degrees, peak);
    }

    private static int opaquePixels(BufferedImage image) {
        return (int) Arrays.stream(image.getRGB(0, 0, WIDTH, WIDTH, null, 0, WIDTH))
                .filter(pixel -> pixel >>> 24 > 0)
                .count();
    }

    /** At every 10 blocks, but none at the foot and the peak. */
    @ParameterizedTest
    @CsvSource({"100, 0, 9", "100, 45, 9", "50, 200, 4", "55, 0, 5", "140, 0, 13", "10, 0, 0", "0, 0, 0"})
    void aConeHasALineEveryTenBlocks(int peak, int degrees, int expected) {
        double radius = 0.9 * peak; // too steep to see its back
        BufferedImage image = render((x, y) -> (int) (65535 * Math.max(0, 1 - Math.hypot(x, y) / radius)), degrees,
                peak);
        int lines = 0;
        boolean onLine = false;
        for (int y = 0; y < WIDTH; y++) { // down the slope that faces the viewer
            int pixel = image.getRGB(WIDTH / 2, y);
            boolean dark = pixel >>> 24 == 255 && (pixel & 0xFF) < 130;
            if (dark && !onLine)
                lines++;
            onLine = dark;
        }
        assertEquals(expected, lines);
    }

    @ParameterizedTest
    @CsvSource({"0, 50", "20, 100", "45, 200", "90, 200"})
    void aTurnedOrTallSquareStaysInTheImage(int degrees, int peak) {
        BufferedImage image = render((x, y) -> 65535, degrees, peak);
        assertTrue(opaquePixels(image) > WIDTH * WIDTH / 4);
        for (int i = 0; i < WIDTH; i++) {
            assertEquals(0, image.getRGB(i, 0) >>> 24, "top edge");
            assertEquals(0, image.getRGB(i, WIDTH - 1) >>> 24, "bottom edge");
        }
    }

    @Test
    void anUnreadableBrushIsBlank() {
        assertEquals(0, opaquePixels(render((x, y) -> 0, 0, 50)));
    }

    /**
     * From the south one looks at the far wall of a hole; the near one is hidden.
     */
    @Test
    void aHoleShowsItsFarWallWithLines() {
        BufferedImage hole = render((x, y) -> Math.abs(x) < 60 && Math.abs(y) < 60 ? 65535 : 0, -25, -100);
        BufferedImage hill = render((x, y) -> Math.abs(x) < 60 && Math.abs(y) < 60 ? 65535 : 0, -25, 100);
        assertTrue(opaquePixels(hole) > 0);
        assertTrue(opaquePixels(hole) < opaquePixels(hill), "a hole has nothing above the ground");
        int lines = 0;
        boolean onLine = false;
        for (int y = 0; y < WIDTH; y++) {
            int pixel = hole.getRGB(WIDTH / 2, y);
            boolean dark = pixel >>> 24 == 255 && (pixel & 0xFF) < 100;
            if (dark && !onLine)
                lines++;
            onLine = dark;
        }
        assertTrue(lines >= 5, "lines down the wall: " + lines);
    }
}

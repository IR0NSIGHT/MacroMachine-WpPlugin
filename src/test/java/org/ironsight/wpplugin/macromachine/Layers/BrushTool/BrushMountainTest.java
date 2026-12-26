package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.function.IntBinaryOperator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class BrushMountainTest
{
    private static final int SIZE = 255, WIDTH = 400;

    private static BufferedImage render(IntBinaryOperator strength, int degrees) {
        var strengths = new char[SIZE * SIZE];
        for (int y = 0; y < SIZE; y++)
            for (int x = 0; x < SIZE; x++)
                strengths[y * SIZE + x] = (char) strength.applyAsInt(x - SIZE / 2, y - SIZE / 2);
        return BrushMountain.render(strengths, SIZE, WIDTH, degrees);
    }

    private static int opaquePixels(BufferedImage image) {
        return (int) Arrays.stream(image.getRGB(0, 0, WIDTH, WIDTH, null, 0, WIDTH))
                .filter(pixel -> pixel >>> 24 > 0)
                .count();
    }

    /**
     * Between two lines a cone rises by a tenth: 10 to 90 blocks, none at the foot
     * and the peak.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, 45, 200})
    void aConeHasALineEveryTenBlocks(int degrees) {
        BufferedImage image = render((x, y) -> (int) (65535 * Math.max(0, 1 - Math.hypot(x, y) / 90)), degrees); // too
                                                                                                                 // steep
                                                                                                                 // to
                                                                                                                 // see
                                                                                                                 // its
                                                                                                                 // back
        int lines = 0;
        boolean onLine = false;
        for (int y = 0; y < WIDTH; y++) { // down the slope that faces the viewer
            int pixel = image.getRGB(WIDTH / 2, y);
            boolean dark = pixel >>> 24 == 255 && (pixel & 0xFF) < 130;
            if (dark && !onLine)
                lines++;
            onLine = dark;
        }
        assertEquals(9, lines);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 20, 45, 90})
    void theCornersOfATurnedSquareStayInTheImage(int degrees) {
        BufferedImage image = render((x, y) -> 65535, degrees);
        assertTrue(opaquePixels(image) > WIDTH * WIDTH / 4);
        for (int i = 0; i < WIDTH; i++) {
            assertEquals(0, image.getRGB(i, 0) >>> 24, "top edge");
            assertEquals(0, image.getRGB(i, WIDTH - 1) >>> 24, "bottom edge");
        }
    }

    @Test
    void anUnreadableBrushIsBlank() {
        assertEquals(0, opaquePixels(render((x, y) -> 0, 0)));
    }
}

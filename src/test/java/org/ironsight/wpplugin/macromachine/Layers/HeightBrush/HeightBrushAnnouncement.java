package org.ironsight.wpplugin.macromachine.Layers.HeightBrush;

import static org.ironsight.wpplugin.macromachine.Layers.BrushTool.CrossSectionDiagram.DRY;
import static org.ironsight.wpplugin.macromachine.Layers.BrushTool.CrossSectionDiagram.N;

import java.awt.geom.Path2D;
import java.io.File;
import java.util.Arrays;
import java.util.List;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.CrossSectionDiagram;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.CrossSectionDiagram.Note;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.CrossSectionDiagram.Scene;

/**
 * Draws {@code imgs/heightbrush/announcement.png}: one cross-section per Height
 * Brush mode and one for Transform water, from hand-built example scenes. JDK
 * only; run from the repository root:
 * {@code java src/test/java/.../HeightBrushAnnouncement.java [out.png]}.
 */
public class HeightBrushAnnouncement
{
    private static final int[] NO_WATER = new int[N];

    static {
        Arrays.fill(NO_WATER, DRY);
    }

    public static void main(String[] args) throws Exception {
        var mountain = new Path2D.Double();
        mountain.moveTo(20, 6);
        mountain.lineTo(33, 32);
        mountain.lineTo(49, 16);
        mountain.lineTo(65, 64);
        mountain.lineTo(1, 64);
        mountain.closePath();
        new CrossSectionDiagram("Height Brush", List.of(mountain),
                "WorldPainter's Height, Flatten, Smooth and Raise Mountain in one tool. Five modes; Tab cycles them.",
                List.of(raiseLower(), flatten(), flattenUpDown(), smooth(), mountain(), transformWater()))
                .write(new File(args.length > 0 ? args[0] : "imgs/heightbrush/announcement.png"));
    }

    /** The strength of WorldPainter's round Sine brush. */
    private static double strength(int x, int cursor, int radius) {
        int distance = Math.abs(x - cursor);
        return distance > radius ? 0 : (Math.cos(Math.PI * distance / radius) + 1) / 2;
    }

    static Scene raiseLower() {
        int[] before = new int[N], after = new int[N];
        int cursor = 17, radius = 14;
        for (int x = 0; x < N; x++) {
            before[x] = 66 + (x % 6 < 2 ? 2 : 0) + (x % 9 == 4 ? 1 : 0);
            after[x] = before[x] + (int) Math.round(10 * strength(x, cursor, radius));
        }
        return new Scene("Raise/Lower",
                "Left raises, right lowers. Every position moves from its own height, weighted by the brush, "
                        + "so the terrain keeps its bumps.",
                before, after, NO_WATER, NO_WATER, cursor, cursor - radius, cursor + radius, null,
                List.of(new Note(cursor, "raised", true)), new int[0]);
    }

    private static int[] hillAndValley() {
        int[] t = new int[N];
        for (int x = 0; x < N; x++)
            t[x] = (int) Math.round(72 - 6.5 * Math.sin(2 * Math.PI * (x - 1) / 34.0));
        return t;
    }

    static Scene flatten() {
        int[] before = hillAndValley(), after = before.clone();
        for (int x = 3; x <= 32; x++)
            after[x] = 72;
        return new Scene("Flatten",
                "Pulls the terrain up or down to the target. Auto takes the target from where the stroke starts; "
                        + "or type it, or pick it from the map.",
                before, after, NO_WATER, NO_WATER, 17, 3, 32, 72,
                List.of(new Note(9, "raised", true), new Note(26, "lowered", false)), new int[0]);
    }

    static Scene flattenUpDown() {
        int[] before = hillAndValley(), after = before.clone();
        for (int x = 3; x <= 32; x++)
            after[x] = Math.max(before[x], 72);
        return new Scene("Flatten up/down",
                "Left click only raises to the target, right click only lowers. "
                        + "Shown: a left click; what is above the target stays.",
                before, after, NO_WATER, NO_WATER, 17, 3, 32, 72,
                List.of(new Note(9, "raised", true), new Note(26, "stays", null)), new int[0]);
    }

    /**
     * Three ticks at full strength, averaging 11 blocks across as the tool does.
     */
    static Scene smooth() {
        int[] before = new int[N];
        int[] rough = {0, 3, -2, 5, 1, -3, 4, 7, -1, 2, -4, 3};
        for (int x = 0; x < N; x++)
            before[x] = 70 + (int) Math.round(3 * Math.sin(x / 6.0)) + rough[x * 7 % rough.length];
        int cursor = 17, radius = 16;
        double[] heights = Arrays.stream(before).asDoubleStream().toArray();
        for (int tick = 0; tick < 3; tick++) {
            double[] now = heights.clone();
            for (int x = 0; x < N; x++)
                heights[x] += strength(x, cursor, radius)
                        * (Arrays.stream(now, Math.max(0, x - 5), Math.min(N, x + 6)).average().orElseThrow() - now[x]);
        }
        int[] after = Arrays.stream(heights).mapToInt(height -> (int) Math.round(height)).toArray();
        return new Scene("Smooth",
                "Pulls every position toward the average height around it. Holding the button evens the terrain out.",
                before, after, NO_WATER, NO_WATER, cursor, cursor - radius, cursor + radius, null, List.of(),
                new int[0]);
    }

    /**
     * The world's bottom at -64, so only the mountain's top reaches the surface.
     */
    static Scene mountain() {
        int[] before = new int[N], after = new int[N];
        int cursor = 17, bottom = -64, peak = 78;
        for (int x = 0; x < N; x++) {
            before[x] = 65 + (int) Math.round(1.5 * Math.sin(x / 3.0));
            after[x] = Math.max(before[x], bottom + (int) Math.round((peak - bottom) * strength(x, cursor, 40)));
        }
        return new Scene("Mountain",
                "Left raises a mountain in the shape of the brush, right takes it back to the old ground or digs a hole. "
                        + "Its base is the bottom of the world: a wide brush gives gentle slopes.",
                before, after, NO_WATER, NO_WATER, cursor, 0, N - 1, null,
                List.of(new Note(cursor, "+1 per tick", true)), new int[0]);
    }

    static Scene transformWater() {
        int[] before = new int[N], after = new int[N], water = new int[N], moved = new int[N];
        int cursor = 17, radius = 16;
        for (int x = 0; x < N; x++) {
            before[x] = 63 + (int) Math.round(7 * Math.pow((x - 17) / 13.0, 2));
            water[x] = before[x] < 67 ? 67 : DRY;
            int raised = (int) Math.round(9 * strength(x, cursor, radius));
            after[x] = before[x] + raised;
            moved[x] = water[x] == DRY ? DRY : water[x] + raised;
        }
        return new Scene("Transform water",
                "A tool setting for Raise/Lower: water and lava move along with the terrain, so their depth stays. "
                        + "Without it the water surface stays where it is.",
                before, after, water, moved, cursor, cursor - radius, cursor + radius, null, List.of(),
                new int[]{12, 17, 22});
    }
}

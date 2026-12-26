package org.ironsight.wpplugin.macromachine.Layers.WaterBrush;

import static org.ironsight.wpplugin.macromachine.Layers.BrushTool.CrossSectionDiagram.DRY;
import static org.ironsight.wpplugin.macromachine.Layers.BrushTool.CrossSectionDiagram.N;

import java.awt.geom.Path2D;
import java.io.File;
import java.util.List;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.CrossSectionDiagram;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.CrossSectionDiagram.Note;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.CrossSectionDiagram.Scene;

/**
 * Draws {@code imgs/waterbrush/announcement.png}: one cross-section per Water
 * Brush mode, from hand-built example scenes. JDK only; run from the repository
 * root: {@code java src/test/java/.../WaterBrushAnnouncement.java [out.png]}.
 */
public class WaterBrushAnnouncement
{
    public static void main(String[] args) throws Exception {
        new CrossSectionDiagram("Water Brush", List.of(drop(8, 18, 26), drop(40, 2, 40)),
                "Paint water like terrain with WorldPainter's brush, radius, intensity and filter. "
                        + "Four modes; Tab cycles them.",
                List.of(raiseLower(), flatten(), flattenUpDown(), setDepth()))
                .write(new File(args.length > 0 ? args[0] : "imgs/waterbrush/announcement.png"));
    }

    // ---- scenes ----

    /**
     * Raise/Lower as the tool runs it: a held left click over a pond, 8 ticks of
     * one block each with a cosine brush. Each tick pulls every position up toward
     * the surface under the cursor + 1, weighted by the brush strength there, so
     * the water piles up into a mound under the brush centre.
     */
    static Scene raiseLower() {
        int[] t = new int[N], before = new int[N], after = new int[N];
        for (int x = 0; x < N; x++) {
            t[x] = 64 + (int) Math.round(9 * Math.pow((x - 15) / 15.0, 2));
            if (x >= 19 && x <= 21)
                t[x] += 6; // an island the mound covers
            before[x] = t[x] < 70 ? 70 : DRY;
        }
        int cursor = 15, radius = 13, ticks = 8;
        double[] surface = new double[N];
        for (int x = 0; x < N; x++)
            surface[x] = before[x] != DRY ? before[x] : t[x];
        for (int tick = 0; tick < ticks; tick++) {
            double level = surface[cursor] + 1;
            for (int x = cursor - radius; x <= cursor + radius; x++) {
                double strength = (Math.cos(Math.PI * Math.abs(x - cursor) / radius) + 1) / 2;
                if (level > surface[x])
                    surface[x] += strength * (level - surface[x]);
            }
        }
        for (int x = 0; x < N; x++) {
            int level = (int) Math.round(surface[x]);
            after[x] = level > t[x] ? level : DRY;
        }
        return new Scene("Raise/Lower",
                "Left raises, right lowers, from the surface under the cursor. Each tick pulls the brushed "
                        + "positions toward that level, weighted by the brush, so holding the button piles the "
                        + "water up under the brush centre.",
                t, t, before, after, cursor, cursor - radius, cursor + radius, null,
                List.of(new Note(cursor, "+1 per tick", true)), new int[0]);
    }

    static int[] twoPonds() {
        int[] t = new int[N];
        for (int x = 0; x < N; x++) {
            if (x <= 15)
                t[x] = 62 + (int) Math.round(14 * Math.pow((x - 7) / 8.0, 2));
            else if (x <= 19)
                t[x] = 79;
            else
                t[x] = Math.min(81, 68 + (int) Math.round(14 * Math.pow((x - 28) / 8.0, 2)));
        }
        return t;
    }

    static int[] twoPondsWater(int[] t) {
        int[] w = new int[N];
        for (int x = 0; x < N; x++)
            w[x] = x <= 15 ? (t[x] < 67 ? 67 : DRY) : x >= 20 ? (t[x] < 77 ? 77 : DRY) : DRY;
        return w;
    }

    static Scene flatten() {
        int[] t = twoPonds(), before = twoPondsWater(t), after = new int[N];
        for (int x = 0; x < N; x++)
            after[x] = x >= 1 && x <= 34 ? (t[x] < 72 ? 72 : DRY) : before[x];
        return new Scene("Flatten",
                "Pulls the water surface up or down to the target, regardless of the terrain. "
                        + "Auto takes the target from where the stroke starts.",
                t, t, before, after, 7, 1, 34, 72, List.of(new Note(7, "raised", true), new Note(28, "lowered", false)),
                new int[0]);
    }

    static Scene flattenUpDown() {
        int[] t = twoPonds(), before = twoPondsWater(t), after = new int[N];
        for (int x = 0; x < N; x++) {
            boolean raise = x >= 1 && x <= 34 && t[x] < 72 && (before[x] == DRY || before[x] < 72);
            after[x] = raise ? 72 : before[x];
        }
        return new Scene("Flatten up/down",
                "Left click only raises to the target, right click only lowers. "
                        + "Shown: a left click over both ponds; the higher one stays.",
                t, t, before, after, 7, 1, 34, 72, List.of(new Note(7, "raised", true), new Note(28, "stays", null)),
                new int[0]);
    }

    static Scene setDepth() {
        int[] t = new int[N], before = new int[N], after = new int[N];
        for (int x = 0; x < N; x++) {
            t[x] = (int) Math.round(76 - x * 0.33 + 2.2 * Math.sin(x * 0.55));
            before[x] = DRY;
        }
        for (int x = 0; x < N; x++)
            after[x] = x >= 4 && x <= 31 ? t[x] + 3 : DRY;
        return new Scene("Set depth",
                "Sets the water 3 blocks above each position's terrain, so it follows the "
                        + "terrain. Right click removes the water, like the Sponge.",
                t, t, before, after, 17, 4, 31, null, List.of(), new int[]{8, 17, 26});
    }

    /** A droplet outline with its tip at (cx, top), {@code size} tall. */
    static Path2D drop(double cx, double top, double size) {
        double r = size * 0.36, cy = top + size - r;
        var p = new Path2D.Double();
        p.moveTo(cx, top);
        p.curveTo(cx + r * 0.35, top + size * 0.28, cx + r, cy - r * 0.55, cx + r, cy);
        p.curveTo(cx + r, cy + r * 0.55, cx + r * 0.55, cy + r, cx, cy + r);
        p.curveTo(cx - r * 0.55, cy + r, cx - r, cy + r * 0.55, cx - r, cy);
        p.curveTo(cx - r, cy - r * 0.55, cx - r * 0.35, top + size * 0.28, cx, top);
        return p;
    }
}

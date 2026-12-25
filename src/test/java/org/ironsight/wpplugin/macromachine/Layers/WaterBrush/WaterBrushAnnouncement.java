package org.ironsight.wpplugin.macromachine.Layers.WaterBrush;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * Draws {@code imgs/waterbrush/announcement.png}: one terrain cross-section per
 * Water Brush mode (x horizontal, y = height), water before (dashed) and after
 * (blue). Hand-built example scenes, JDK only; run from the repository root:
 * {@code java src/test/java/.../WaterBrushAnnouncement.java [out.png]}.
 */
public class WaterBrushAnnouncement
{
    static final int W = 1600, H = 1000, N = 36, Y_MIN = 60, Y_MAX = 83, DRY = Integer.MIN_VALUE;
    static final Color BG = new Color(0x161616), SURFACE = new Color(0x222222), BORDER = new Color(255, 255, 255, 56),
            TEXT = Color.WHITE, MUTED = new Color(0xb0b0b0), SUBTLE = new Color(0x969696), ACCENT = new Color(0xcdc7ff),
            WATER = new Color(0x3f8fd6), WATER_LINE = new Color(0x8bc4ff), DIRT = new Color(0x6b5236),
            DIRT_DARK = new Color(0x4e3b27), GRASS = new Color(0x84bc85), GRID = new Color(255, 255, 255, 18);
    static final String FONT = "Segoe UI";

    /** A label above a column; {@code up} null for no arrow. */
    record Note(int column, String text, Boolean up) {
    }

    record Scene(String title, String subtitle, int[] terrain, int[] before, int[] after, int cursor, int brushFrom,
            int brushTo, Integer target, List<Note> notes, int[] depthMarks) {
    }

    public static void main(String[] args) throws Exception {
        var image = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setColor(BG);
        g.fillRect(0, 0, W, H);
        header(g);
        List<Scene> scenes = List.of(raiseLower(), flatten(), flattenUpDown(), setDepth());
        int margin = 40, gap = 24, top = 178, bottom = H - 76;
        int pw = (W - 2 * margin - gap) / 2, ph = (bottom - top - gap) / 2;
        for (int i = 0; i < scenes.size(); i++)
            panel(g, scenes.get(i), margin + (i % 2) * (pw + gap), top + (i / 2) * (ph + gap), pw, ph);
        legend(g, H - 48);
        g.dispose();
        ImageIO.write(image, "png", new File(args.length > 0 ? args[0] : "imgs/waterbrush/announcement.png"));
    }

    // ---- scenes ----

    /**
     * Raise/Lower as the tool runs it: a held left click over a pond, 8 ticks of
     * one block each with a cosine brush. Each tick pulls every column up toward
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
                        + "columns toward that level, weighted by the brush, so holding the button piles the "
                        + "water up under the brush centre.",
                t, before, after, cursor, cursor - radius, cursor + radius, null,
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
                t, before, after, 7, 1, 34, 72, List.of(new Note(7, "raised", true), new Note(28, "lowered", false)),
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
                t, before, after, 7, 1, 34, 72, List.of(new Note(7, "raised", true), new Note(28, "stays", null)),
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
                "Sets the water 3 blocks above each column's terrain, so it follows the "
                        + "terrain. Right click removes the water, like the Sponge.",
                t, before, after, 17, 4, 31, null, List.of(), new int[]{8, 17, 26});
    }

    // ---- drawing ----

    static void header(Graphics2D g) {
        int x = 40, y = 40;
        g.setColor(ACCENT);
        g.setStroke(new BasicStroke(4.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(drop(x + 8, y + 18, 26));
        g.draw(drop(x + 40, y + 2, 40));
        g.setFont(new Font(FONT, Font.BOLD, 60));
        g.setColor(TEXT);
        g.drawString("Water Brush", x + 100, y + 62);
        int titleRight = x + 100 + g.getFontMetrics().stringWidth("Water Brush");
        g.setFont(new Font(FONT, Font.BOLD, 16));
        String tag = "NEW IN MACROMACHINE";
        int tw = g.getFontMetrics().stringWidth(tag) + 24;
        g.setColor(ACCENT);
        g.fill(new RoundRectangle2D.Float(titleRight + 24, y + 30, tw, 32, 32, 32));
        g.setColor(BG);
        g.drawString(tag, titleRight + 36, y + 52);
        g.setFont(new Font(FONT, Font.PLAIN, 22));
        g.setColor(MUTED);
        g.drawString("Paint water like terrain with WorldPainter's brush, radius, intensity and filter. "
                + "Four modes; Tab cycles them.", x + 100, y + 104);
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

    static void panel(Graphics2D g, Scene s, int px, int py, int pw, int ph) {
        g.setColor(SURFACE);
        g.fill(new RoundRectangle2D.Float(px, py, pw, ph, 18, 18));
        g.setColor(BORDER);
        g.setStroke(new BasicStroke(1f));
        g.draw(new RoundRectangle2D.Float(px + 0.5f, py + 0.5f, pw - 1, ph - 1, 18, 18));

        g.setFont(new Font(FONT, Font.BOLD, 28));
        g.setColor(TEXT);
        g.drawString(s.title(), px + 24, py + 44);
        g.setFont(new Font(FONT, Font.PLAIN, 15));
        g.setColor(MUTED);
        int lineY = py + 70;
        for (String line : wrap(g.getFontMetrics(), s.subtitle(), pw - 48)) {
            g.drawString(line, px + 24, lineY);
            lineY += 20;
        }

        int left = px + 74, right = px + pw - 28, top = py + 152, bottom = py + ph - 40;
        double cw = (right - left) / (double) N, rh = (bottom - top) / (double) (Y_MAX - Y_MIN);
        java.util.function.IntToDoubleFunction yOf = h -> bottom - (h - Y_MIN) * rh;
        java.util.function.IntToDoubleFunction xOf = c -> left + c * cw;

        // grid and height labels
        g.setFont(new Font(FONT, Font.PLAIN, 13));
        FontMetrics fm = g.getFontMetrics();
        for (int h = 65; h < Y_MAX; h += 5) {
            int y = (int) Math.round(yOf.applyAsDouble(h));
            g.setColor(GRID);
            g.drawLine(left, y, right, y);
            g.setColor(SUBTLE);
            String label = "Y " + h;
            g.drawString(label, left - 12 - fm.stringWidth(label), y + fm.getAscent() / 2 - 2);
        }

        int[] t = s.terrain(), b = s.before(), a = s.after();
        // water before: faint
        for (int c = 0; c < N; c++)
            if (b[c] != DRY)
                fillColumn(g, new Color(WATER.getRed(), WATER.getGreen(), WATER.getBlue(), 55), xOf, yOf, c, t[c], b[c],
                        cw);
        // water after
        for (int c = 0; c < N; c++)
            if (a[c] != DRY)
                fillColumn(g, new Color(WATER.getRed(), WATER.getGreen(), WATER.getBlue(), 215), xOf, yOf, c, t[c],
                        a[c], cw);
        // terrain
        for (int c = 0; c < N; c++) {
            double x0 = xOf.applyAsDouble(c), x1 = xOf.applyAsDouble(c + 1), yt = yOf.applyAsDouble(t[c]);
            g.setColor((c & 1) == 0 ? DIRT : new Color(0x654d33));
            g.fill(new java.awt.geom.Rectangle2D.Double(x0, yt, x1 - x0 + 0.6, bottom - yt));
            g.setColor(GRASS);
            g.fill(new java.awt.geom.Rectangle2D.Double(x0, yt, x1 - x0 + 0.6, Math.min(5, rh * 0.45)));
        }
        g.setColor(DIRT_DARK);
        g.drawLine(left, bottom, right, bottom);
        // water surface before: dashed
        g.setColor(WATER_LINE);
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[]{6, 5}, 0));
        for (int c = 0; c < N; c++)
            if (b[c] != DRY) {
                double y = yOf.applyAsDouble(b[c]);
                g.draw(new java.awt.geom.Line2D.Double(xOf.applyAsDouble(c), y, xOf.applyAsDouble(c + 1), y));
            }
        // target
        if (s.target() != null) {
            double y = yOf.applyAsDouble(s.target());
            g.setColor(ACCENT);
            g.setStroke(new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[]{10, 6}, 0));
            g.draw(new java.awt.geom.Line2D.Double(left, y, right, y));
            g.setFont(new Font(FONT, Font.BOLD, 14));
            String label = "Target Y " + s.target();
            int w = g.getFontMetrics().stringWidth(label) + 14;
            g.setColor(SURFACE);
            g.fill(new RoundRectangle2D.Double(right - w, y - 24, w, 20, 10, 10));
            g.setColor(ACCENT);
            g.drawString(label, (float) (right - w + 7), (float) (y - 9));
        }
        // depth marks
        for (int c : s.depthMarks()) {
            double x = xOf.applyAsDouble(c) + cw / 2, y0 = yOf.applyAsDouble(a[c]), y1 = yOf.applyAsDouble(t[c]);
            g.setColor(TEXT);
            g.setStroke(new BasicStroke(1.6f));
            g.draw(new java.awt.geom.Line2D.Double(x, y0 + 3, x, y1 - 3));
            arrowHead(g, x, y0 + 2, true);
            arrowHead(g, x, y1 - 2, false);
            g.setFont(new Font(FONT, Font.BOLD, 14));
            g.drawString("3", (float) (x + 6), (float) ((y0 + y1) / 2 + 5));
        }
        // notes
        g.setFont(new Font(FONT, Font.BOLD, 14));
        for (Note n : s.notes()) {
            int level = a[n.column()] != DRY ? a[n.column()] : t[n.column()];
            int ref = b[n.column()] != DRY ? Math.max(level, b[n.column()]) : level;
            double x = xOf.applyAsDouble(n.column()) + cw / 2, y = yOf.applyAsDouble(ref) - 12;
            String text = (n.up() == null ? "" : n.up() ? "\u2191 " : "\u2193 ") + n.text();
            int w = g.getFontMetrics().stringWidth(text);
            g.setColor(TEXT);
            g.drawString(text, (float) (x - w / 2.0), (float) y);
        }
        // brush span and cursor
        double by = top - 14;
        g.setColor(MUTED);
        g.setStroke(new BasicStroke(1.5f));
        double bx0 = xOf.applyAsDouble(s.brushFrom()), bx1 = xOf.applyAsDouble(s.brushTo() + 1);
        g.draw(new java.awt.geom.Line2D.Double(bx0, by, bx1, by));
        g.draw(new java.awt.geom.Line2D.Double(bx0, by - 5, bx0, by + 5));
        g.draw(new java.awt.geom.Line2D.Double(bx1, by - 5, bx1, by + 5));
        g.setFont(new Font(FONT, Font.PLAIN, 13));
        g.drawString("brush", (float) (bx1 - g.getFontMetrics().stringWidth("brush") - 4), (float) (by - 6));
        double cx = xOf.applyAsDouble(s.cursor()) + cw / 2;
        var tri = new Path2D.Double();
        tri.moveTo(cx - 8, by - 20);
        tri.lineTo(cx + 8, by - 20);
        tri.lineTo(cx, by - 6);
        tri.closePath();
        g.setColor(ACCENT);
        g.fill(tri);
        g.drawString("cursor", (float) (cx + 12), (float) (by - 9));

        // axes
        g.setColor(SUBTLE);
        g.setStroke(new BasicStroke(1.5f));
        int ax = px + 24, ay = py + ph - 16;
        g.drawLine(ax, ay, ax + 34, ay);
        arrowRight(g, ax + 36, ay);
        g.drawLine(ax, ay, ax, ay - 34);
        arrowHead(g, ax, ay - 36, true);
        g.setFont(new Font(FONT, Font.ITALIC, 13));
        g.drawString("x", ax + 40, ay + 4);
        g.drawString("y", ax - 4, ay - 42);
    }

    static void fillColumn(Graphics2D g, Color color, java.util.function.IntToDoubleFunction xOf,
            java.util.function.IntToDoubleFunction yOf, int c, int terrain, int level, double cw) {
        double x0 = xOf.applyAsDouble(c), y0 = yOf.applyAsDouble(level), y1 = yOf.applyAsDouble(terrain);
        g.setColor(color);
        g.fill(new java.awt.geom.Rectangle2D.Double(x0, y0, cw + 0.6, y1 - y0));
    }

    static void arrowHead(Graphics2D g, double x, double y, boolean up) {
        var p = new Path2D.Double();
        double d = up ? 1 : -1;
        p.moveTo(x, y);
        p.lineTo(x - 4.5, y + 7 * d);
        p.lineTo(x + 4.5, y + 7 * d);
        p.closePath();
        g.fill(p);
    }

    static void arrowRight(Graphics2D g, double x, double y) {
        var p = new Path2D.Double();
        p.moveTo(x, y);
        p.lineTo(x - 7, y - 4.5);
        p.lineTo(x - 7, y + 4.5);
        p.closePath();
        g.fill(p);
    }

    static void legend(Graphics2D g, int y) {
        g.setFont(new Font(FONT, Font.PLAIN, 15));
        FontMetrics fm = g.getFontMetrics();
        int x = 40;
        x = legendItem(g, fm, x, y, "terrain", (gg, lx) -> {
            gg.setColor(DIRT);
            gg.fillRect(lx, y - 12, 22, 14);
            gg.setColor(GRASS);
            gg.fillRect(lx, y - 12, 22, 4);
        });
        x = legendItem(g, fm, x, y, "water after the stroke", (gg, lx) -> {
            gg.setColor(new Color(WATER.getRed(), WATER.getGreen(), WATER.getBlue(), 215));
            gg.fillRect(lx, y - 12, 22, 14);
        });
        x = legendItem(g, fm, x, y, "water before", (gg, lx) -> {
            gg.setColor(new Color(WATER.getRed(), WATER.getGreen(), WATER.getBlue(), 55));
            gg.fillRect(lx, y - 12, 22, 14);
            gg.setColor(WATER_LINE);
            gg.setStroke(new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[]{6, 5}, 0));
            gg.drawLine(lx, y - 12, lx + 22, y - 12);
        });
        x = legendItem(g, fm, x, y, "flatten target", (gg, lx) -> {
            gg.setColor(ACCENT);
            gg.setStroke(new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[]{8, 5}, 0));
            gg.drawLine(lx, y - 5, lx + 22, y - 5);
        });
        g.setColor(SUBTLE);
        String axes = "Cross-sections: x = horizontal position, y = height. One block per column.";
        g.drawString(axes, W - 40 - fm.stringWidth(axes), y);
    }

    interface Swatch
    {
        void draw(Graphics2D g, int x);
    }

    static int legendItem(Graphics2D g, FontMetrics fm, int x, int y, String text, Swatch swatch) {
        Graphics2D gg = (Graphics2D) g.create();
        swatch.draw(gg, x);
        gg.dispose();
        g.setColor(MUTED);
        g.drawString(text, x + 30, y);
        return x + 30 + fm.stringWidth(text) + 34;
    }

    static List<String> wrap(FontMetrics fm, String text, int width) {
        var lines = new java.util.ArrayList<String>();
        var line = new StringBuilder();
        for (String word : text.split(" ")) {
            String next = line.isEmpty() ? word : line + " " + word;
            if (fm.stringWidth(next) > width && !line.isEmpty()) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else
                line = new StringBuilder(next);
        }
        if (!line.isEmpty())
            lines.add(line.toString());
        return lines;
    }
}

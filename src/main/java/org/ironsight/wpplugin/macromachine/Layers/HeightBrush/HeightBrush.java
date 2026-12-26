package org.ironsight.wpplugin.macromachine.Layers.HeightBrush;

import java.awt.*;
import java.util.List;
import java.util.Locale;
import javax.swing.*;
import org.ironsight.wpplugin.macromachine.Gui.HelpDialog;
import org.ironsight.wpplugin.macromachine.Gui.HelpDialog.HelpItem;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.BrushMode;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.BrushTool;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.Direction;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.Positions;
import org.ironsight.wpplugin.macromachine.Layers.WaterBrush.DefaultWaterLevel;
import org.pepsoft.worldpainter.Dimension;
import org.pepsoft.worldpainter.brushes.Brush;
import org.pepsoft.worldpainter.operations.StandardOptionsPanel;
import org.pepsoft.worldpainter.panels.DefaultFilter;

/**
 * Shapes the terrain with WorldPainter's brush: WorldPainter's Height, Flatten,
 * Smooth and Raise Mountain as modes of one tool.
 */
public class HeightBrush extends BrushTool<HeightBrush.Mode>
{
    public static final String HELP_TITLE = "Height Brush";
    public static final String HELP_EXPLANATION = """
            Use the Height Brush to shape the terrain with WorldPainter's brush, radius, intensity and filter. It combines WorldPainter's Height, Flatten, Smooth and Raise Mountain tools: Raise/Lower moves the terrain up or down and keeps its bumps. Flatten pulls it to a target height; Flatten up/down only raises or only lowers it to the target. Smooth evens it out. Mountain raises the shape of the brush out of the ground, or digs it in as a hole; the other button takes it back.
            """;
    public static final List<HelpItem> HELP_ITEMS = List.of(new HelpItem("Left click / drag",
            "Raise/Lower: raise the terrain. Flatten: pull it to the target. Flatten up/down: raise it to the target. Smooth: even it out. Mountain: raise a mountain"),
            new HelpItem("Right click / drag",
                    "Raise/Lower: lower the terrain. Flatten up/down: lower it to the target. Mountain: take the mountain under the cursor back, or dig a hole. Flatten and Smooth: nothing"),
            new HelpItem("Taking a mountain back",
                    "A right click on a mountain raised with this tool lowers it to the ground that was there before and stops; click again to dig a hole. A left click in a hole fills it the same way. The tool remembers the ground until WorldPainter closes, but not where undo or another tool changed the terrain since"),
            new HelpItem("Ctrl + left click",
                    "Flatten modes: pick the target (the terrain height on dry land; on water choose terrain height or water surface), turns Auto off"),
            new HelpItem("Tab / Mode menu (top left)",
                    "Cycle the modes: Raise/Lower, Flatten, Flatten up/down, Smooth, Mountain"),
            new HelpItem("Type a number",
                    "Flatten modes: the target height, decimals allowed (digit keys then type instead of setting WorldPainter's intensity). Enter confirms, Esc restores, a stroke keeps the typed number"),
            new HelpItem("Target button", "Click it to type the target"),
            new HelpItem("Auto",
                    "On at first: each Flatten stroke takes the terrain height where it starts as its target. A stroke that starts off the map flattens to Y 42, the floor of the endless ocean WorldPainter can put around a map"),
            new HelpItem("Tool > Apply theme",
                    "Off at first: paint the brushed positions with the terrain and layers the dimension's theme has for their new height, over what is there"),
            new HelpItem("Tool > Transform water",
                    "Raise/Lower only, off at first: water and lava move along with the terrain, so their depth stays the same and dry land stays dry. Off: the water surface stays where it is"),
            new HelpItem("Next to the mouse",
                    "The terrain height, the most the running stroke has raised or lowered the terrain anywhere (Max), the slope, and the water depth where there is water"),
            new HelpItem("Edge of the map",
                    "A stroke may start off the map; it paints where the brush overlaps the map. In Mountain, a right click with the cursor off the map digs down to the bottom of the world"),
            new HelpItem("Brush card (top left)",
                    "The brush in use, as a mountain with a contour line every 10 blocks, and from the side, with WorldPainter's radius and intensity. Height in the picker sets how high both are drawn (100% is 100 blocks); it does not change how they paint. The same contour lines follow the mouse on the map and show where the brush will paint. Click it to choose another brush from a grid of WorldPainter's and your custom brushes: search by name or folder, double-click or Choose to use one"),
            new HelpItem("C / Contour (toolbar)",
                    "Shows or hides the brush's contour lines at the mouse. On at first. While you paint they dim to half, so the terrain shows. Orange lines and a warning at the mouse: the radius is larger than the brush's image, so painted detail gets blurry"),
            new HelpItem("Tool > Trim brushes...",
                    "Cuts the empty edges off the image files of your custom brushes, so a brush fills its radius and paints larger. It asks first, says how many files change, and keeps the originals in the folder 'brush backups' beside WorldPainter's brushes folder. WorldPainter stretches every image to a square, so a brush longer than wide keeps some empty edge"),
            new HelpItem("Ctrl + Z", "Takes back a whole stroke: each stroke is one undo step"),
            new HelpItem("Settings",
                    "Mode, target, Auto and the tool settings stay when you switch tools, until WorldPainter closes"));

    /** The order is Tab's cycle. */
    enum Mode implements BrushMode {
        RAISE_LOWER("Raise/Lower", "Left click raises the terrain, right click lowers it; its bumps stay"), FLATTEN(
                "Flatten",
                "Left click pulls the terrain up or down to the target; right click does nothing"), FLATTEN_UP_DOWN(
                        "Flatten up/down",
                        "Left click only raises the terrain to the target, right click only lowers it"), SMOOTH(
                                "Smooth",
                                "Left click evens the terrain out; right click does nothing"), MOUNTAIN("Mountain",
                                        "Left click raises a mountain in the shape of the brush; right click takes it back, or digs a hole");

        private final String title, tooltip;

        Mode(String title, String tooltip) {
            this.title = title;
            this.tooltip = tooltip;
        }

        @Override
        public String title() {
            return title;
        }

        @Override
        public String tooltip() {
            return tooltip;
        }

        @Override
        public boolean flattens() {
            return this == FLATTEN || this == FLATTEN_UP_DOWN;
        }

        boolean usesRightClick() {
            return this != FLATTEN && this != SMOOTH;
        }
    }

    private static final String NAME = "Height Brush";
    /**
     * Auto's target for a stroke that starts off the map: the floor of the endless
     * ocean WorldPainter exports around a map with the water at 62.
     */
    static final int OCEAN_FLOOR = 42;

    private boolean applyTheme, transformWater;
    /** The running stroke; null between strokes and while picking the target. */
    private TerrainStroke stroke;
    /** Made for the current brush by the first Mountain tick; null before. */
    private MountainShape mountain;
    /** What Mountain made in the dimension it last painted; null before. */
    private MountainMemory mountains;
    /**
     * Where the running Mountain stroke started; NaN while it was only off the map.
     */
    private double foot;
    /** The running Mountain stroke takes a mountain or hole back. */
    private boolean takingBack;

    private final JPanel optionsPanel = new StandardOptionsPanel(NAME, """
            <ul><li>Left-click: Raise/Lower raises the terrain; Flatten pulls it to the target; \
            Flatten up/down raises it to the target; Smooth evens it out; Mountain raises a mountain
            <li>Right-click: Raise/Lower lowers the terrain; Flatten up/down lowers it to the target; \
            Mountain takes the mountain back or digs a hole; Flatten and Smooth do nothing
            <li>Ctrl + left click picks the target (Flatten modes)
            <li>Tab cycles the modes
            <li>Mode, target and Tool are on the map; the box at its bottom right lists the keys</ul>""");

    public HeightBrush() {
        super(NAME, "Raise, lower, flatten or smooth the terrain, or raise a mountain, with the brush",
                "macromachine-height-brush", Mode.RAISE_LOWER, false, "/icons/mountain.svg");
        setAutoTooltip("Each stroke takes the terrain height where it starts as its target (Y " + OCEAN_FLOOR
                + " off the map)");
    }

    @Override
    public JPanel getOptionsPanel() {
        return optionsPanel;
    }

    @Override
    protected void showHelp() {
        new HelpDialog(null, HELP_TITLE, HELP_EXPLANATION, HELP_ITEMS).setVisible(true);
    }

    @Override
    protected float initialTarget(Dimension dimension) {
        return DefaultWaterLevel.of(dimension);
    }

    // ---- painting ----

    @Override
    protected void tick(int centreX, int centreY, boolean inverse, boolean first, float dynamicLevel) {
        Dimension dimension = getDimension();
        if (dimension == null || getBrush() == null)
            return; // probably some kind of race condition, as in WorldPainter's own brushes
        if (first)
            stroke = startStroke(dimension, centreX, centreY, inverse);
        if (stroke == null)
            return;
        dimension.setEventsInhibited(true);
        try {
            switch (mode()) {
                case RAISE_LOWER -> raiseLower(dimension, centreX, centreY, inverse, dynamicLevel);
                case FLATTEN -> flatten(centreX, centreY, dynamicLevel, Direction.BOTH);
                case FLATTEN_UP_DOWN ->
                    flatten(centreX, centreY, dynamicLevel, inverse ? Direction.DOWN : Direction.UP);
                case SMOOTH -> smooth(centreX, centreY, dynamicLevel);
                case MOUNTAIN -> mountain(dimension, centreX, centreY, inverse, first, dynamicLevel);
            }
        } finally {
            dimension.setEventsInhibited(false);
        }
        repaintHud();
    }

    /** Null if this press paints nothing. */
    private TerrainStroke startStroke(Dimension dimension, int x, int y, boolean inverse) {
        keepTypedValue();
        boolean onMap = Positions.onMap(dimension, x, y);
        if (mode().flattens() && isCtrlDown() && !inverse) {
            if (onMap)
                pickTarget(dimension, x, y);
            else
                Toolkit.getDefaultToolkit().beep(); // nothing to pick there
            return null;
        }
        if (inverse && !mode().usesRightClick())
            return null;
        if (mode().flattens()) {
            if (autoTarget())
                setTarget(onMap ? dimension.getHeightAt(x, y) : OCEAN_FLOOR);
            else if (onMap)
                warnIfNoEffect(dimension.getHeightAt(x, y), inverse);
        }
        return new TerrainStroke(dimension, applyTheme, transformWater && mode() == Mode.RAISE_LOWER);
    }

    @Override
    protected boolean painting() {
        return stroke != null;
    }

    @Override
    protected void finished() {
        stroke = null;
        repaintHud(); // the readout drops the stroke's change
    }

    /** As the Height tool: (2 x intensity)^2 blocks per tick. */
    private void raiseLower(Dimension dimension, int centreX, int centreY, boolean inverse, float dynamicLevel) {
        float blocks = (float) Math.pow(dynamicLevel * getLevel() * 2, 2.0);
        float limit = inverse ? dimension.getMinHeight() : dimension.getMaxHeight() - 1;
        // the filter's heights are limits too, as for the Height tool
        if (getFilter() instanceof DefaultFilter filter) {
            if (inverse && filter.getAboveLevel() != Integer.MIN_VALUE)
                limit = Math.max(limit, filter.getAboveLevel());
            else if (!inverse && filter.getBelowLevel() != Integer.MIN_VALUE)
                limit = Math.min(limit, filter.getBelowLevel());
        }
        int radius = getEffectiveRadius();
        for (int x = centreX - radius; x <= centreX + radius; x++)
            for (int y = centreY - radius; y <= centreY + radius; y++)
                if (Positions.onMap(dimension, x, y)) {
                    float strength = getFullStrength(centreX, centreY, x, y);
                    if (strength > 0f)
                        stroke.move(x, y, strength, inverse ? -blocks : blocks, limit);
                }
    }

    private void flatten(int centreX, int centreY, float dynamicLevel, Direction direction) {
        int radius = getEffectiveRadius();
        float goal = target();
        for (int x = centreX - radius; x <= centreX + radius; x++)
            for (int y = centreY - radius; y <= centreY + radius; y++) {
                // includes the intensity, as for the Flatten tool
                float strength = dynamicLevel * getStrength(centreX, centreY, x, y);
                if (strength > 0f)
                    stroke.pull(x, y, strength, goal, direction);
            }
    }

    private void smooth(int centreX, int centreY, float dynamicLevel) {
        int radius = getEffectiveRadius(), left = centreX - radius, top = centreY - radius, size = 2 * radius + 1;
        float[][] averages = stroke.averages(left, top, size);
        for (int i = 0; i < size; i++)
            for (int j = 0; j < size; j++) {
                float strength = dynamicLevel * getStrength(centreX, centreY, left + i, top + j);
                if (strength > 0f)
                    stroke.pull(left + i, top + j, strength, averages[i][j], Direction.BOTH);
            }
    }

    /**
     * Raises the brush's shape out of the ground: its foot is where the stroke
     * starts, or the ground itself where that is lower, so no edge appears around
     * the brush. A hole is the same downwards. The opposite button first takes a
     * mountain or hole back ({@link #takeBack}). Off the map, as WorldPainter's
     * Raise Mountain: raising does nothing there, digging goes all the way down.
     */
    private void mountain(Dimension dimension, int centreX, int centreY, boolean inverse, boolean first,
            float dynamicLevel) {
        if (mountain == null)
            mountain = new MountainShape(getBrush());
        if (mountains == null || !mountains.isFor(dimension))
            mountains = new MountainMemory(dimension);
        int peakX = centreX + mountain.peakX, peakY = centreY + mountain.peakY;
        boolean onMap = Positions.onMap(dimension, peakX, peakY);
        if (first) {
            takingBack = onMap && mountains.side(peakX, peakY) == (inverse ? 1 : -1);
            foot = Double.NaN;
        }
        if (Double.isNaN(foot) && onMap)
            foot = mountains.ground(peakX, peakY); // a mountain already there grows on, from its own foot
        double blocks = Math.pow(dynamicLevel * getLevel() * 2, 2.0);
        int bottom = dimension.getMinHeight(), top = dimension.getMaxHeight() - 1;
        double peak = onMap
                ? Math.clamp(mountains.height(peakX, peakY) + (inverse ? -blocks : blocks), bottom, top)
                : bottom;
        double start = !Double.isNaN(foot) ? foot : inverse ? top : bottom;
        var filter = getFilter();
        int radius = getEffectiveRadius();
        for (int x = centreX - radius; x <= centreX + radius; x++)
            for (int y = centreY - radius; y <= centreY + radius; y++) {
                if (!Positions.onMap(dimension, x, y))
                    continue;
                float share = mountain.share(centreX, centreY, x, y);
                float strength = share <= 0f ? 0f : filter == null ? 1f : filter.modifyStrength(x, y, 1f);
                if (strength <= 0f)
                    continue;
                if (takingBack) {
                    takeBack(x, y, blocks * share * strength, inverse);
                    continue;
                }
                double height = mountains.height(x, y), ground = mountains.ground(x, y);
                double base = inverse ? Math.max(start, ground) : Math.min(start, ground);
                double goal = base + (peak - base) * share;
                if (inverse ? goal < height : goal > height)
                    build(x, y, height + strength * (goal - height));
            }
    }

    /**
     * One tick of the stroke that made the mountain (or hole), backwards: a tick
     * moves a mountain by {@code blocks} at every position it covers. Before the
     * tick that first covered it the position was ground, so it is ground again
     * below that; the stroke stops there, however long the button is held.
     */
    private void takeBack(int x, int y, double blocks, boolean mountainAbove) {
        if (mountains.side(x, y) != (mountainAbove ? 1 : -1))
            return;
        double height = mountains.height(x, y) + (mountainAbove ? -blocks : blocks);
        double before = mountains.entry(x, y) - height;
        double tolerance = Math.min(0.001, blocks / 2); // for the sums of fractions
        if (mountainAbove ? before > tolerance : before < -tolerance) {
            stroke.pull(x, y, 1f, (float) mountains.ground(x, y), Direction.BOTH);
            mountains.forget(x, y);
        } else
            build(x, y, height);
    }

    private void build(int x, int y, double height) {
        mountains.build(x, y, height);
        stroke.pull(x, y, 1f, (float) height, Direction.BOTH);
        mountains.written(x, y);
    }

    @Override
    protected void brushChanged(Brush brush) {
        super.brushChanged(brush);
        mountain = null;
    }

    /**
     * A Flatten up/down stroke whose target cannot move the terrain where it starts
     * says so, instead of silently painting nothing.
     */
    private void warnIfNoEffect(float terrain, boolean inverse) {
        if (mode() != Mode.FLATTEN_UP_DOWN || (inverse ? target() < terrain : target() > terrain))
            return;
        showMessage("Target: " + targetText() + " is not " + (inverse ? "below" : "above") + " the terrain here (Y "
                + digits(terrain) + ")");
    }

    // ---- settings ----

    void setApplyTheme(boolean applyTheme) {
        this.applyTheme = applyTheme;
    }

    void setTransformWater(boolean transformWater) {
        this.transformWater = transformWater;
        repaintHud(); // the explanation names it
    }

    boolean applyTheme() {
        return applyTheme;
    }

    boolean transformWater() {
        return transformWater;
    }

    @Override
    protected void addSettings(JPopupMenu menu) {
        var theme = new JCheckBoxMenuItem("Apply theme", applyTheme);
        theme.setName("HeightBrush.ApplyTheme");
        theme.setToolTipText("Paint the brushed positions with the terrain and layers the dimension's theme "
                + "has for their new height");
        theme.addActionListener(event -> setApplyTheme(theme.isSelected()));
        menu.add(theme);
        if (mode() != Mode.RAISE_LOWER)
            return;
        var water = new JCheckBoxMenuItem("Transform water", transformWater);
        water.setName("HeightBrush.TransformWater");
        water.setToolTipText("Water and lava move along with the terrain, so their depth stays the same");
        water.addActionListener(event -> setTransformWater(water.isSelected()));
        menu.add(water);
    }

    // ---- HUD texts ----

    /**
     * What the mouse is over, as "Terrain 74.3 Max +5.0 Slope 12° Depth 3": the
     * depth only where there is water. While a stroke runs, also its largest change
     * anywhere, not only under the mouse.
     */
    @Override
    protected String readout(Dimension dimension, int x, int y) {
        var text = new StringBuilder("Terrain ").append(oneDecimal(dimension.getHeightAt(x, y)));
        if (stroke != null) {
            String up = "+" + oneDecimal(stroke.highest()), down = "-" + oneDecimal(Math.abs(stroke.lowest()));
            text.append("   Max ").append(down.equals("-0.0") ? up : up.equals("+0.0") ? down : up + " / " + down);
        }
        // WorldPainter's slope compares with the neighbours, which the map's edge lacks
        if (Positions.onMap(dimension, x - 1, y - 1) && Positions.onMap(dimension, x + 1, y + 1)
                && Positions.onMap(dimension, x - 1, y + 1) && Positions.onMap(dimension, x + 1, y - 1))
            text.append("   Slope ")
                    .append(Math.round(Math.toDegrees(Math.atan(dimension.getSlope(x, y)))))
                    .append("°");
        if (Positions.isWet(dimension, x, y))
            text.append("   Depth ").append(dimension.getWaterLevelAt(x, y) - dimension.getIntHeightAt(x, y));
        return text.toString();
    }

    private static String oneDecimal(float value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    @Override
    protected List<String> modeExplanation() {
        String to = autoTarget() ? "the height where the stroke starts" : targetText();
        String terrain = transformWater ? "terrain and water" : "terrain";
        return switch (mode()) {
            case RAISE_LOWER -> List.of("Left drag: raise " + terrain, "Right drag: lower " + terrain);
            case FLATTEN -> List.of("Left drag: flatten terrain to " + to);
            case FLATTEN_UP_DOWN -> List.of("Left drag: raise terrain to " + to, "Right drag: lower terrain to " + to);
            case SMOOTH -> List.of("Left drag: smooth terrain");
            case MOUNTAIN -> List.of("Left drag: raise a mountain", "Right drag: take it back, or dig a hole");
        };
    }
}

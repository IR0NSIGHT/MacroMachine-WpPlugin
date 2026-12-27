package org.ironsight.wpplugin.macromachine.Layers.HeightBrush;

import org.ironsight.wpplugin.macromachine.Layers.BrushTool.TypedNumber;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.PlacedBrush;
import org.pepsoft.worldpainter.brushes.RotatedBrush;
import java.awt.geom.NoninvertibleTransformException;
import java.awt.geom.AffineTransform;
import java.awt.*;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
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
                    "A right click on a mountain raised with this tool lowers it to the ground that was there before and stops; click again to dig a hole. A left click in a hole fills it the same way. The tool remembers the ground until you close the world, but not where undo or another tool changed the terrain since"),
            new HelpItem("Place mountain",
                    "Left click places a mountain in the shape of the brush; it stays there, and the terrain already shows it. Drag it, or its handles, to move, turn and scale it (Shift: precisely); a click on its node, or Editor in the toolbar, switches to Apply strength, whose handle pulls it up or down. X or Mirror flips it, the brush's rotation and the brush picker work on it too. It keeps the radius it was placed with; changing the brush's radius does not resize it. After Apply, the next click places the same mountain again, with its size, rotation, mirroring, strength and anchor; before that click, the mouse wheel and WorldPainter's rotation resize and turn it, and Esc goes back to the brush's radius and rotation. The lines show it with one line every 10 blocks. Strength is how many blocks it rises above the ground at its anchor, up to 2000, negative for a hole; beyond the map's top or bottom it is cut off. Apply or Enter keeps it, as one undo step however long you changed it; Cancel, Esc or Ctrl + Z removes it and the terrain is as before. Until it is applied it is not saved with the world"),
            new HelpItem("Ctrl + left click",
                    "Flatten modes: pick the target (the terrain height on dry land; on water choose terrain height or water surface), turns Auto off"),
            new HelpItem("Tab / Mode menu (top left)",
                    "Cycle the modes: Raise/Lower, Flatten, Flatten up/down, Smooth, Mountain, Place mountain"),
            new HelpItem("Type a number",
                    "Flatten modes: the target height, decimals allowed (digit keys then type instead of setting WorldPainter's intensity). Enter confirms, Esc restores, a stroke keeps the typed number. Place mountain: its strength in blocks; press - after the digits for a hole, since - alone makes the brush smaller"),
            new HelpItem("Target button", "Click it to type the target"),
            new HelpItem("Auto",
                    "On at first: each Flatten stroke takes the terrain height where it starts as its target. A stroke that starts off the map flattens to Y 42, the floor of the endless ocean WorldPainter can put around a map"),
            new HelpItem("Tool > Apply theme",
                    "Off at first: paint the brushed positions with the terrain and layers the dimension's theme has for their new height, over what is there"),
            new HelpItem("Tool > Place as Mountain / Raise",
                    "Place mountain only. Mountain, on at first: it rises from the ground at its anchor, and hills lower than it disappear in it. The anchor is the crosshair below the node: drag it to a valley or a hill to rise from the ground there; it travels with the mountain, and a double click puts it back at the node. Raise: it adds its height to the terrain, so hills below it stay on it"),
            new HelpItem("Tool > Transform water",
                    "Raise/Lower only, off at first: water and lava move along with the terrain, so their depth stays the same and dry land stays dry. Off: the water surface stays where it is"),
            new HelpItem("Next to the mouse",
                    "The terrain height, the most the running stroke has raised or lowered the terrain anywhere (Max), the slope, and the water depth where there is water"),
            new HelpItem("Edge of the map",
                    "A stroke may start off the map; it paints where the brush overlaps the map. In Mountain, a right click with the cursor off the map digs down to the bottom of the world"),
            new HelpItem("Brush card (top left)",
                    "The brush in use, as a mountain with a contour line every 10 blocks, and from the side, with WorldPainter's radius and intensity. Height in the picker sets how high both are drawn (100% is 100 blocks, below 0 a hole), Rotation turns the brushes in the grid; neither changes how they paint. The same contour lines follow the mouse on the map and show where the brush will paint. Click it to choose another brush from a grid of WorldPainter's and your custom brushes: search by name or folder, double-click or Choose to use one"),
            new HelpItem("C / Contour (toolbar)",
                    "Shows or hides the brush's contour lines at the mouse. On at first. While you paint they dim to half, so the terrain shows. Orange lines and a warning at the mouse: the radius is larger than the brush's image, so painted detail gets blurry"),
            new HelpItem("Tool > Trim brushes...",
                    "Cuts the empty edges off the image files of your custom brushes, so a brush fills its radius and paints larger. A panel says what it does; Run starts it. It keeps the originals in the folder 'brush backups' beside WorldPainter's brushes folder. WorldPainter stretches every image to a square, so a brush longer than wide keeps some empty edge"),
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
                                        "Left click raises a mountain in the shape of the brush; right click takes it back, or digs a hole"), PLACE_MOUNTAIN(
                                                "Place mountain",
                                                "Left click places a mountain in the shape of the brush: move, turn, scale and mirror it, then apply it");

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
            return this != FLATTEN && this != SMOOTH && this != PLACE_MOUNTAIN;
        }
    }

    private static final String NAME = "Height Brush";
    /**
     * Auto's target for a stroke that starts off the map: the floor of the endless
     * ocean WorldPainter exports around a map with the water at 62.
     */
    static final int OCEAN_FLOOR = 42;
    /** Of Place mountain, in blocks, up and down. */
    private static final int MAX_STRENGTH = 2000;

    private boolean applyTheme, transformWater;
    /**
     * Place mountain adds to the terrain, as Raise, instead of raising a mountain
     * from the ground at its anchor.
     */
    private boolean placesRaise;
    /** The running stroke; null between strokes and while picking the target. */
    private TerrainStroke stroke;
    /** Made for the current brush by the first Mountain tick; null before. */
    private MountainShape mountain;
    /** What Mountain made, for as long as WorldPainter has the dimension. */
    private final Map<Dimension, Map<Long, MountainMemory.Page>> made = new WeakHashMap<>();
    /** For the running Mountain stroke. */
    private MountainMemory mountains;
    /**
     * Where the running Mountain stroke started; NaN while it was only off the map.
     */
    private double foot;
    /**
     * Place mountain: where and how it is placed, and its height in blocks,
     * negative for a hole.
     */
    private final PlacedBrush placed = new PlacedBrush();
    private int applyStrength = 50;
    private final TypedNumber strengthNumber = new TypedNumber("strength", "Apply strength", "", true,
            () -> applyStrength, height -> setStrength((int) Math.round(height)));
    /**
     * The placed mountain on the terrain until it is applied or removed; null
     * without one.
     */
    private TerrainPreview preview;
    private PlacedMountain.Samples samples;
    /**
     * A preview that takes longer than this many milliseconds waits for the mouse
     * to pause this long.
     */
    private static final int SLOW_PREVIEW = 80, PREVIEW_PAUSE = 250;
    private long previewMillis;
    private final Timer previewTimer = new Timer(0, event -> updatePreview());
    /** The running Mountain stroke takes a mountain or hole back. */
    private boolean takingBack;

    private final JPanel optionsPanel = new StandardOptionsPanel(NAME, """
            <ul><li>Left-click: Raise/Lower raises the terrain; Flatten pulls it to the target; \
            Flatten up/down raises it to the target; Smooth evens it out; Mountain raises a mountain
            <li>Right-click: Raise/Lower lowers the terrain; Flatten up/down lowers it to the target; \
            Mountain takes the mountain back or digs a hole; the other modes do nothing
            <li>Place mountain: left-click places it; move, turn, scale and mirror it, then Apply
            <li>Ctrl + left click picks the target (Flatten modes)
            <li>Tab cycles the modes
            <li>Mode, target and Tool are on the map; the box beside the brush card lists the keys</ul>""");

    public HeightBrush() {
        super(NAME, "Raise, lower, flatten or smooth the terrain, or raise a mountain, with the brush",
                "macromachine-height-brush", Mode.RAISE_LOWER, false, "/icons/mountain.svg");
        previewTimer.setRepeats(false);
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
        if (mode() == Mode.PLACE_MOUNTAIN)
            return; // the mouse places and drags; only Apply changes the terrain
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
                case PLACE_MOUNTAIN -> {
                }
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
        if (mode() == Mode.MOUNTAIN)
            mountains = new MountainMemory(dimension, made.computeIfAbsent(dimension, missing -> new HashMap<>()));
        return new TerrainStroke(dimension, applyTheme, transformWater && mode() == Mode.RAISE_LOWER);
    }

    @Override
    protected boolean painting() {
        return stroke != null || preview != null;
    }

    @Override
    protected void finished() {
        stroke = null;
        mountains = null;
        repaintHud(); // the readout drops the stroke's change
    }

    private void raiseLower(Dimension dimension, int centreX, int centreY, boolean inverse, float dynamicLevel) {
        float blocks = raisedPerTick(dynamicLevel);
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
                double goal = goal(ground, start, peak, share, inverse);
                if (inverse ? goal < height : goal > height)
                    build(x, y, height + strength * (goal - height));
            }
    }

    /**
     * The mountain's height at a position: its foot is {@code foot}, or the ground
     * itself where that is lower, so no edge appears around it; a hole is the same
     * downwards.
     */
    static double goal(double ground, double foot, double peak, double share, boolean hole) {
        double base = hole ? Math.max(foot, ground) : Math.min(foot, ground);
        return base + (peak - base) * share;
    }

    // ---- Place mountain ----

    @Override
    protected PlacedBrush placed() {
        return mode() == Mode.PLACE_MOUNTAIN ? placed : null;
    }

    /**
     * Height of the mountain Apply raises, in blocks above the ground at its
     * anchor; negative digs a hole.
     */
    void setStrength(int blocks) {
        applyStrength = Math.clamp(blocks, -MAX_STRENGTH, MAX_STRENGTH);
        valueChanged();
        placedChanged(false);
    }

    @Override
    protected int contourHeight() {
        return mode() == Mode.PLACE_MOUNTAIN ? applyStrength : super.contourHeight();
    }

    /** Why the placed mountain cannot be raised, or null if it can. */
    private String placedProblem(Dimension dimension) {
        AffineTransform toWorld = placed.toWorld(ownDegrees());
        Point foot = placed.foot(ownDegrees());
        if (!placesRaise && !Positions.onMap(dimension, foot.x, foot.y))
            return "Move its anchor onto the map: the mountain rises from the ground there";
        if (applyStrength == 0)
            return "Its strength is 0: type another";
        return toWorld.getDeterminant() == 0 ? "It is scaled to nothing: make it larger" : null;
    }

    /**
     * The terrain follows the placed mountain, as it does a running stroke. Quick
     * ones follow the mouse; large ones wait until it pauses.
     */
    @Override
    protected void showPlaced(boolean settled) {
        boolean slow = previewMillis > SLOW_PREVIEW;
        if (previewTimer.isRunning() && !settled && !slow)
            return; // shows the latest state when it is due
        previewTimer.setInitialDelay(settled ? 0 : slow ? PREVIEW_PAUSE : (int) Math.max(30, 2 * previewMillis));
        previewTimer.restart();
    }

    @Override
    protected void hidePlaced() {
        previewTimer.stop();
        if (preview != null)
            preview.restore();
        preview = null;
    }

    private void updatePreview() {
        previewTimer.stop();
        Dimension dimension = getDimension();
        if (dimension == null || !hasPlaced()) {
            hidePlaced();
            return;
        }
        if (preview != null && (preview.dimension != dimension || preview.filter != getFilter()))
            hidePlaced();
        if (preview == null)
            preview = new TerrainPreview(dimension, getFilter());
        long start = System.nanoTime();
        preview.adoptChanges();
        if (placedProblem(dimension) != null)
            preview.restore();
        else
            try {
                AffineTransform toWorld = placed.toWorld(ownDegrees());
                samples = PlacedMountain.Samples.of(
                        getBrush() instanceof RotatedBrush turned ? turned.getBrush() : getBrush(), toWorld, samples);
                Point at = placed.foot(ownDegrees());
                double foot = placesRaise ? Double.NaN : preview.ground(at.x, at.y);
                preview.show(new PlacedMountain(samples, toWorld), foot, applyStrength);
            } catch (NoninvertibleTransformException exception) {
                preview.restore(); // scaled to nothing
            }
        previewMillis = (System.nanoTime() - start) / 1_000_000;
        repaintHud();
    }

    @Override
    protected float groundAt(Dimension dimension, int x, int y) {
        return preview != null && preview.dimension == dimension
                ? preview.ground(x, y)
                : super.groundAt(dimension, x, y);
    }

    @Override
    protected boolean usesAnchor() {
        return !placesRaise;
    }

    @Override
    protected void brushImagesReloaded() {
        samples = null;
        mountain = null;
        placedChanged(true);
    }

    @Override
    protected boolean applyPlaced() {
        Dimension dimension = getDimension();
        if (dimension == null)
            return false;
        String problem = placedProblem(dimension);
        if (problem != null) {
            showMessage(problem);
            return false;
        }
        updatePreview();
        if (applyTheme)
            preview.applyTheme();
        preview = null; // it stays
        dimension.armSavePoint(); // everything since it was placed is one undo step
        showMessage((placesRaise
                ? applyStrength > 0 ? "Terrain raised" : "Terrain lowered"
                : applyStrength > 0 ? "Mountain raised" : "Hole dug") + "; Ctrl + Z takes it back");
        return true;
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

    void setPlacesRaise(boolean placesRaise) {
        this.placesRaise = placesRaise;
        placedChanged(true);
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
        if (mode() == Mode.PLACE_MOUNTAIN)
            addPlacingSettings(menu);
        if (mode() != Mode.RAISE_LOWER)
            return;
        var water = new JCheckBoxMenuItem("Transform water", transformWater);
        water.setName("HeightBrush.TransformWater");
        water.setToolTipText("Water and lava move along with the terrain, so their depth stays the same");
        water.addActionListener(event -> setTransformWater(water.isSelected()));
        menu.add(water);
    }

    private void addPlacingSettings(JPopupMenu menu) {
        var mountain = new JRadioButtonMenuItem("Place as Mountain", !placesRaise);
        mountain.setName("HeightBrush.PlaceAsMountain");
        mountain.setToolTipText(
                "It rises from the ground at its anchor, as in the Mountain mode: hills below it disappear in it");
        mountain.addActionListener(event -> setPlacesRaise(false));
        var raise = new JRadioButtonMenuItem("Place as Raise", placesRaise);
        raise.setName("HeightBrush.PlaceAsRaise");
        raise.setToolTipText("It adds to the terrain, as in the Raise/Lower mode: hills below it stay on it");
        raise.addActionListener(event -> setPlacesRaise(true));
        var group = new ButtonGroup();
        group.add(mountain);
        group.add(raise);
        menu.addSeparator();
        menu.add(mountain);
        menu.add(raise);
    }

    @Override
    protected TypedNumber modeNumber() {
        return mode() == Mode.PLACE_MOUNTAIN ? strengthNumber : super.modeNumber();
    }

    @Override
    protected boolean picksNumber() {
        return mode() != Mode.PLACE_MOUNTAIN;
    }

    @Override
    protected String valueText() {
        return mode() == Mode.PLACE_MOUNTAIN ? "Strength: " + applyStrength : super.valueText();
    }

    @Override
    protected String valueTooltip() {
        return mode() == Mode.PLACE_MOUNTAIN
                ? "How strongly the brush is applied: the blocks the mountain rises above the ground at its anchor, negative for a hole. Click or type a number over the map, then - for a negative one"
                : super.valueTooltip();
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
            case PLACE_MOUNTAIN -> hasPlaced()
                    ? List.of("Drag it or its handles · Shift: precisely · Click its node: next editor",
                            "X: mirror · Enter: apply · Esc: remove",
                            placesRaise
                                    ? "Placed as Raise: adds to the terrain (Tool menu)"
                                    : "Drag the crosshair: the ground it rises from · Double click: reset")
                    : placed.repeats()
                            ? List.of("Left click: place the last mountain again",
                                    "Brush radius and rotation: resize and turn it · Esc: as the brush")
                            : List.of("Left click: place a mountain");
        };
    }
}

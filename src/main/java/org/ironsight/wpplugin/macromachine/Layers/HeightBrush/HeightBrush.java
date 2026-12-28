package org.ironsight.wpplugin.macromachine.Layers.HeightBrush;

import static org.ironsight.wpplugin.macromachine.i18n.Texts.number;
import static org.ironsight.wpplugin.macromachine.i18n.Texts.tr;

import org.ironsight.wpplugin.macromachine.Layers.BrushTool.TypedNumber;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.PlacedBrush;
import java.awt.geom.NoninvertibleTransformException;
import java.awt.geom.AffineTransform;
import java.awt.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import javax.swing.*;
import org.ironsight.wpplugin.macromachine.Gui.HelpCatalog;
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
    /** The order is Tab's cycle. */
    enum Mode implements BrushMode {
        RAISE_LOWER(tr("heightBrush.mode.raiseLower"), tr("heightBrush.mode.raiseLower.tooltip")), FLATTEN(
                tr("heightBrush.mode.flatten"),
                tr("heightBrush.mode.flatten.tooltip")), FLATTEN_UP_DOWN(tr("heightBrush.mode.flattenUpDown"),
                        tr("heightBrush.mode.flattenUpDown.tooltip")), SMOOTH(tr("heightBrush.mode.smooth"),
                                tr("heightBrush.mode.smooth.tooltip")), MOUNTAIN(tr("heightBrush.mode.mountain"),
                                        tr("heightBrush.mode.mountain.tooltip")), PLACE_MOUNTAIN(
                                                tr("heightBrush.mode.placeMountain"),
                                                tr("heightBrush.mode.placeMountain.tooltip"));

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

    private static final String NAME = tr("heightBrush.name");
    /**
     * Auto's target for a stroke that starts off the map: the floor of the endless
     * ocean WorldPainter exports around a map with the water at 62.
     */
    static final int OCEAN_FLOOR = 42;
    /** Of Place mountain, in blocks, up and down. */
    private static final int MAX_STRENGTH = 2000;

    private boolean applyTheme, transformWater;
    /**
     * Place mountain adds to the terrain, as Raise/Lower, instead of raising a
     * mountain from the ground at its anchor.
     */
    private boolean addsToTerrain;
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
    private final TypedNumber strengthNumber = new TypedNumber(tr("heightBrush.strength.noun"),
            tr("heightBrush.strength.label"), "", true, () -> applyStrength,
            height -> setStrength((int) Math.round(height)));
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

    private final JPanel optionsPanel = new StandardOptionsPanel(NAME, tr("heightBrush.options"));

    public HeightBrush() {
        super("HeightBrush", NAME, tr("heightBrush.description"), "macromachine-height-brush", Mode.RAISE_LOWER, false,
                "/icons/mountain.svg");
        previewTimer.setRepeats(false);
        setAutoTooltip(tr("heightBrush.auto.tooltip", OCEAN_FLOOR));
    }

    @Override
    public JPanel getOptionsPanel() {
        return optionsPanel;
    }

    @Override
    protected void showHelp() {
        HelpCatalog.HEIGHT.createDialog(null).setVisible(true);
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
        AffineTransform toWorld = placed.toWorld();
        Point foot = placed.foot();
        if (!addsToTerrain && !Positions.onMap(dimension, foot.x, foot.y))
            return tr("heightBrush.problem.anchor");
        if (applyStrength == 0)
            return tr("heightBrush.problem.strength");
        return toWorld.getDeterminant() == 0 ? tr("heightBrush.problem.scale") : null;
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
                AffineTransform toWorld = placed.toWorld();
                samples = PlacedMountain.Samples.of(uprightBrush(), toWorld, samples);
                Point at = placed.foot();
                double foot = addsToTerrain ? Double.NaN : preview.ground(at.x, at.y);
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
        showMessage(addsToTerrain
                ? applyStrength > 0 ? tr("heightBrush.applied.terrainRaised") : tr("heightBrush.applied.terrainLowered")
                : applyStrength > 0 ? tr("heightBrush.applied.mountainRaised") : tr("heightBrush.applied.holeDug"));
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
        showMessage(tr(inverse ? "heightBrush.noEffect.below" : "heightBrush.noEffect.above", targetText(),
                digits(terrain)));
    }

    // ---- settings ----

    void setApplyTheme(boolean applyTheme) {
        this.applyTheme = applyTheme;
    }

    void setTransformWater(boolean transformWater) {
        this.transformWater = transformWater;
        repaintHud(); // the explanation names it
    }

    @Override
    protected boolean addsToTerrain() {
        return addsToTerrain;
    }

    @Override
    protected void setAddsToTerrain(boolean adds) {
        addsToTerrain = adds;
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
        var theme = new JCheckBoxMenuItem(tr("heightBrush.applyTheme"), applyTheme);
        theme.setName("HeightBrush.ApplyTheme");
        theme.setToolTipText(tr("heightBrush.applyTheme.tooltip"));
        theme.addActionListener(event -> setApplyTheme(theme.isSelected()));
        menu.add(theme);
        if (mode() != Mode.RAISE_LOWER)
            return;
        var water = new JCheckBoxMenuItem(tr("heightBrush.transformWater"), transformWater);
        water.setName("HeightBrush.TransformWater");
        water.setToolTipText(tr("heightBrush.transformWater.tooltip"));
        water.addActionListener(event -> setTransformWater(water.isSelected()));
        menu.add(water);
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
        return mode() == Mode.PLACE_MOUNTAIN ? tr("heightBrush.strength.value", applyStrength) : super.valueText();
    }

    @Override
    protected String valueTooltip() {
        return mode() == Mode.PLACE_MOUNTAIN ? tr("heightBrush.strength.tooltip") : super.valueTooltip();
    }

    // ---- HUD texts ----

    /**
     * What the mouse is over, as "Terrain 74.3 Max +5.0 Slope 12° Depth 3": the
     * depth only where there is water. While a stroke runs, also its largest change
     * anywhere, not only under the mouse.
     */
    @Override
    protected String readout(Dimension dimension, int x, int y) {
        var parts = new ArrayList<String>();
        parts.add(tr("heightBrush.readout.terrain", oneDecimal(dimension.getHeightAt(x, y))));
        if (stroke != null) {
            String up = "+" + oneDecimal(stroke.highest()), down = "-" + oneDecimal(Math.abs(stroke.lowest()));
            parts.add(tr("heightBrush.readout.max",
                    down.equals("-0.0") ? up : up.equals("+0.0") ? down : up + " / " + down));
        }
        // WorldPainter's slope compares with the neighbours, which the map's edge lacks
        if (Positions.onMap(dimension, x - 1, y - 1) && Positions.onMap(dimension, x + 1, y + 1)
                && Positions.onMap(dimension, x - 1, y + 1) && Positions.onMap(dimension, x + 1, y - 1))
            parts.add(tr("heightBrush.readout.slope", Math.round(Math.toDegrees(Math.atan(dimension.getSlope(x, y))))));
        if (Positions.isWet(dimension, x, y))
            parts.add(
                    tr("heightBrush.readout.depth", dimension.getWaterLevelAt(x, y) - dimension.getIntHeightAt(x, y)));
        return String.join("   ", parts);
    }

    private static String oneDecimal(float value) {
        return number("%.1f", value);
    }

    @Override
    protected List<String> modeExplanation() {
        String to = autoTarget() ? tr("heightBrush.to.auto") : targetText();
        return switch (mode()) {
            case RAISE_LOWER -> transformWater
                    ? List.of(tr("heightBrush.hint.raiseWithWater"), tr("heightBrush.hint.lowerWithWater"))
                    : List.of(tr("heightBrush.hint.raise"), tr("heightBrush.hint.lower"));
            case FLATTEN -> List.of(tr("heightBrush.hint.flatten", to));
            case FLATTEN_UP_DOWN -> List.of(tr("heightBrush.hint.raiseTo", to), tr("heightBrush.hint.lowerTo", to));
            case SMOOTH -> List.of(tr("heightBrush.hint.smooth"));
            case MOUNTAIN -> List.of(tr("heightBrush.hint.mountain"), tr("heightBrush.hint.mountainBack"));
            case PLACE_MOUNTAIN -> hasPlaced()
                    ? List.of(tr("heightBrush.hint.placed"), tr("heightBrush.hint.placedKeys"),
                            addsToTerrain ? tr("heightBrush.hint.adds") : tr("heightBrush.hint.anchor"))
                    : placed.repeats()
                            ? List.of(tr("heightBrush.hint.repeat"), tr("heightBrush.hint.repeatKeys"))
                            : List.of(tr("heightBrush.hint.place"));
        };
    }
}

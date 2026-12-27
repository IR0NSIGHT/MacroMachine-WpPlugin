package org.ironsight.wpplugin.macromachine.Layers.WaterBrush;

import java.awt.*;
import java.util.List;
import javax.swing.*;
import org.ironsight.wpplugin.macromachine.Gui.HelpDialog;
import org.ironsight.wpplugin.macromachine.Gui.HelpDialog.HelpItem;
import org.ironsight.wpplugin.macromachine.Gui.OperationPanel;
import org.ironsight.wpplugin.macromachine.Gui.OverlayStyle;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.BrushMode;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.BrushTool;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.Direction;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.Positions;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.TypedNumber;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.PathTool;
import org.pepsoft.util.ProgressReceiver;
import org.pepsoft.util.swing.ProgressDialog;
import org.pepsoft.util.swing.ProgressTask;
import org.pepsoft.worldpainter.Dimension;
import org.pepsoft.worldpainter.layers.FloodWithLava;
import org.pepsoft.worldpainter.operations.StandardOptionsPanel;

/**
 * Paints water with WorldPainter's brush. Raise/Lower raises or lowers the
 * water from the surface under the cursor, like Raise Pyramid raises terrain
 * from the height under it; Flatten pulls the water surface to a target height.
 */
public class WaterBrush extends BrushTool<WaterBrush.Mode>
{
    public static final String HELP_TITLE = "Water Brush";
    public static final String HELP_EXPLANATION = """
            Use the Water Brush to paint water with WorldPainter's brush, radius, intensity and filter. Raise/Lower raises or lowers the water toward the surface under the cursor (the terrain, if dry), weighted by the brush; holding the button piles the water up under the brush centre. Flatten pulls the water surface to a target height; Flatten up/down only raises or only lowers it to the target. Set depth puts the water surface a set number of blocks above the terrain.
            """;
    public static final List<HelpItem> HELP_ITEMS = List.of(new HelpItem("Left click / drag",
            "Raise/Lower: raise the water from the surface under the cursor. Flatten: pull the water surface to the target. Flatten up/down: raise it to the target. Set depth: set the water to the depth above the terrain"),
            new HelpItem("Right click / drag",
                    "Raise/Lower: lower the water from the surface under the cursor. Flatten: nothing. Flatten up/down: lower it to the target. Set depth: remove the water, like the Sponge"),
            new HelpItem("Ctrl + left click",
                    "Flatten modes: pick the target (the terrain height on dry land; on water choose terrain height or water surface), turns Auto off. Set depth: pick the water depth there"),
            new HelpItem("Tab / Mode menu (top left)",
                    "Cycle the modes: Raise/Lower, Flatten, Flatten up/down, Set depth"),
            new HelpItem("Type a number",
                    "Flatten modes: the target height; Set depth: the depth (digit keys then type instead of setting WorldPainter's intensity); with Set default water level open: the new level. Enter confirms, Esc restores, a stroke keeps the typed number"),
            new HelpItem("Target / Depth button", "Click it to type the target or the depth"),
            new HelpItem("Set depth and the brush",
                    "Set depth changes the positions where the brush and its filter reach more than 75 %, as WorldPainter paints layers without dithering. The intensity does not matter"),
            new HelpItem("Auto",
                    "On at first: each Flatten stroke takes the water surface (on dry land the terrain) where it starts as its target"),
            new HelpItem("Fluid type menu",
                    "Keep: water stays water, lava stays lava, new water takes the fluid where the stroke starts. Set to water / Set to lava: every position the brush leaves wet becomes that fluid"),
            new HelpItem("Tool > Set default water level...",
                    "Change the dimension's default water level; optionally move the water at that level along (Ctrl + Z takes back the water, not the setting)"),
            new HelpItem("Brush card (top left)",
                    "The brush in use, as a mountain with a contour line every 10 blocks, and from the side, with WorldPainter's radius and intensity. Height in the picker sets how high both are drawn (100% is 100 blocks, below 0 a hole), Rotation turns the brushes in the grid; neither changes how they paint. The same contour lines follow the mouse on the map and show where the brush will paint. Click it to choose another brush from a grid of WorldPainter's and your custom brushes: search by name or folder, double-click or Choose to use one"),
            new HelpItem("C / Contour (toolbar)",
                    "Shows or hides the brush's contour lines at the mouse. On at first. While you paint they dim to half, so the terrain shows. Orange lines and a warning at the mouse: the radius is larger than the brush's image, so painted detail gets blurry"),
            new HelpItem("Tool > Trim brushes...",
                    "Cuts the empty edges off the image files of your custom brushes, so a brush fills its radius and paints larger. A panel says what it does; Run starts it. It keeps the originals in the folder 'brush backups' beside WorldPainter's brushes folder. WorldPainter stretches every image to a square, so a brush longer than wide keeps some empty edge"),
            new HelpItem("Ctrl + Z", "Takes back a whole stroke: each stroke is one undo step"),
            new HelpItem("Next to the mouse",
                    "The brush's detail (how many pixels of its image make one block: the more, the sharper) and its width and height in metres; the terrain height, and the water surface and depth where there is water"),
            new HelpItem("Settings",
                    "Mode, fluid type, target, depth and Auto stay when you switch tools, until WorldPainter closes"),
            new HelpItem("Dry land",
                    "Water lowered to the terrain, or set to depth 0, is removed completely, lava included"),
            new HelpItem("Off the map", "A stroke that starts off the map beeps and paints nothing"));

    /** The order is Tab's cycle. */
    enum Mode implements BrushMode {
        RAISE_LOWER("Raise/Lower", "Raise or lower the water from the surface under the cursor"), FLATTEN("Flatten",
                "Left click pulls the water surface up or down to the target; right click does nothing"), FLATTEN_UP_DOWN(
                        "Flatten up/down",
                        "Left click only raises the water to the target, right click only lowers it"), SET_DEPTH(
                                "Set depth",
                                "Left click sets the water to the depth above the terrain; right click removes the water");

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
    }

    private static final String NAME = "Water Brush";
    private static final int DEFAULT_DEPTH = 3;
    /**
     * Set depth changes a position where pressure x brush x filter exceeds this, as
     * WorldPainter paints a layer without dithering (BitLayerPaint); the intensity
     * is not part of it.
     */
    static final float SET_DEPTH_STRENGTH = 0.75f;

    private WaterStroke.Fluid fluid = WaterStroke.Fluid.KEEP;
    /**
     * Set depth's water depth above the terrain; kept until WorldPainter closes.
     */
    private int depth = DEFAULT_DEPTH;
    private final TypedNumber depthNumber = new TypedNumber("depth", "Water depth", "", true, this::depth,
            blocks -> setDepth((int) Math.clamp(Math.round(blocks), 0, maxDepth())));
    /** The running stroke; null between strokes and while picking the target. */
    private WaterStroke stroke;

    private final PathTool.DropdownButton fluidButton = new PathTool.DropdownButton(fluidText());
    private final JPanel optionsPanel = new StandardOptionsPanel(NAME, """
            <ul><li>Left-click: Raise/Lower raises the water; Flatten pulls it to the target; \
            Flatten up/down raises it to the target
            <li>Left-click in Set depth sets the water to the depth above the terrain
            <li>Right-click: Raise/Lower lowers the water; Flatten does nothing; \
            Flatten up/down lowers it to the target; Set depth removes the water
            <li>Ctrl + left click picks the target (Flatten modes) or the depth (Set depth)
            <li>Tab cycles Raise/Lower, Flatten, Flatten up/down and Set depth
            <li>Mode, fluid, target and depth are on the map; the box beside the brush card lists the keys</ul>""");

    public WaterBrush() {
        super(NAME, "Raise, lower, flatten or set the depth of water with the brush", "macromachine-water-brush",
                Mode.RAISE_LOWER, true, "/icons/droplets.svg");
        setAutoTooltip("Each stroke takes the water surface (on dry land the terrain) where it starts as its target");
        fluidButton.setName("WaterBrush.FluidMenu");
        fluidButton.setToolTipText(
                "Which fluid the brushed positions hold: keep the fluid that is there, or set it to water or lava");
        addDropdown(fluidButton, this::fluidMenu);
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
        if (dimension == null)
            return; // probably some kind of race condition, as in WorldPainter's own brushes
        boolean onMap = Positions.onMap(dimension, centreX, centreY);
        if (first) {
            stroke = null;
            keepTypedValue();
            if (!onMap) {
                Toolkit.getDefaultToolkit().beep(); // as WorldPainter's Flatten: no stroke starts off the map
                return;
            }
            if (modeNumber() != null && isCtrlDown() && !inverse) {
                if (mode() == Mode.SET_DEPTH)
                    pickDepth(dimension, centreX, centreY);
                else
                    pickTarget(dimension, centreX, centreY);
                return; // the rest of this press paints nothing
            }
            if (mode() == Mode.FLATTEN && inverse)
                return; // right click does nothing in Flatten, not even Auto's target
            if (mode().flattens()) {
                if (autoTarget())
                    setTarget(WaterStroke.surfaceOrTerrain(dimension, centreX, centreY));
                else
                    warnIfNoEffect(dimension, centreX, centreY, inverse);
            }
            stroke = new WaterStroke(dimension, fluid, WaterStroke.lavaAt(dimension, centreX, centreY));
        }
        // Raise/Lower moves from the surface under the cursor: off the map there is
        // none
        if (stroke == null || (mode() == Mode.RAISE_LOWER && !onMap))
            return;
        dimension.setEventsInhibited(true);
        try {
            int radius = getEffectiveRadius();
            if (mode() == Mode.RAISE_LOWER) {
                // from the surface under the cursor, like Raise Pyramid
                float blocks = raisedPerTick(dynamicLevel);
                float level = stroke.raiseLowerLevel(centreX, centreY, blocks, inverse);
                var direction = inverse ? Direction.DOWN : Direction.UP;
                for (int x = centreX - radius; x <= centreX + radius; x++)
                    for (int y = centreY - radius; y <= centreY + radius; y++) {
                        // includes WorldPainter's brush filter, as for the Height tool
                        float strength = getFullStrength(centreX, centreY, x, y);
                        if (strength > 0f)
                            stroke.flatten(x, y, strength, level, direction);
                    }
            } else if (mode() == Mode.SET_DEPTH) {
                int blocks = inverse ? 0 : depth(); // right click dries, like the Sponge
                for (int x = centreX - radius; x <= centreX + radius; x++)
                    for (int y = centreY - radius; y <= centreY + radius; y++)
                        if (dynamicLevel * getFullStrength(centreX, centreY, x, y) > SET_DEPTH_STRENGTH)
                            stroke.setDepth(x, y, blocks);
            } else {
                var direction = mode() == Mode.FLATTEN ? Direction.BOTH : inverse ? Direction.DOWN : Direction.UP;
                int goal = Math.round(target());
                for (int x = centreX - radius; x <= centreX + radius; x++)
                    for (int y = centreY - radius; y <= centreY + radius; y++) {
                        // the brush's strength includes the intensity, as for the Flatten tool
                        float strength = dynamicLevel * getStrength(centreX, centreY, x, y);
                        if (strength > 0f)
                            stroke.flatten(x, y, strength, goal, direction);
                    }
            }
        } finally {
            dimension.setEventsInhibited(false);
        }
        repaintHud();
    }

    @Override
    protected boolean painting() {
        return stroke != null;
    }

    @Override
    protected void finished() {
        stroke = null;
        repaintHud(); // the brush's lines are bright again
    }

    /**
     * A Flatten stroke whose target cannot change the water where it starts says
     * so, instead of silently painting nothing.
     */
    private void warnIfNoEffect(Dimension dimension, int x, int y, boolean inverse) {
        int goal = Math.round(target()), terrain = dimension.getIntHeightAt(x, y);
        boolean wet = Positions.isWet(dimension, x, y);
        int here = wet ? dimension.getWaterLevelAt(x, y) : terrain;
        String problem;
        if (mode() == Mode.FLATTEN && !wet && goal <= terrain)
            problem = "is below the terrain here (Y " + terrain + ")";
        else if (mode() == Mode.FLATTEN_UP_DOWN && !inverse && goal <= here)
            problem = "is not above the " + (wet ? "water" : "terrain") + " here (Y " + here + ")";
        else if (mode() == Mode.FLATTEN_UP_DOWN && inverse && goal >= here)
            problem = wet ? "is not below the water here (Y " + here + ")" : "has no water to lower here";
        else
            return;
        showMessage("Target: Y " + goal + " " + problem);
    }

    /**
     * Ctrl + left click in Set depth: the water depth there (0 on dry land) becomes
     * the depth.
     */
    private void pickDepth(Dimension dimension, int x, int y) {
        int terrain = dimension.getIntHeightAt(x, y);
        setDepth(Positions.isWet(dimension, x, y) ? dimension.getWaterLevelAt(x, y) - terrain : 0);
        showMessage("Water depth: " + depth() + " (picked)");
    }

    // ---- settings ----

    WaterStroke.Fluid fluid() {
        return fluid;
    }

    void setFluid(WaterStroke.Fluid fluid) {
        this.fluid = fluid;
        fluidButton.setContent(fluidText(), null);
        valueChanged();
    }

    /**
     * Sets Set depth's depth (from 0 to the dimension's height range) and shows it.
     */
    void setDepth(int blocks) {
        depth = Math.clamp(blocks, 0, maxDepth());
        valueChanged();
    }

    int depth() {
        return Math.clamp(depth, 0, maxDepth());
    }

    private int maxDepth() {
        return maxHeight() - minHeight();
    }

    @Override
    protected TypedNumber modeNumber() {
        return mode() == Mode.SET_DEPTH ? depthNumber : super.modeNumber();
    }

    @Override
    protected String valueText() {
        return mode() == Mode.SET_DEPTH ? "Depth: " + depth() : super.valueText();
    }

    @Override
    protected String valueTooltip() {
        return mode() == Mode.SET_DEPTH
                ? "How many blocks of water Set depth puts above the terrain: click or type a number over the map, or Ctrl + left click the map to pick it"
                : super.valueTooltip();
    }

    private String fluidText() {
        return "Fluid type: " + fluidTitle(fluid);
    }

    private static String fluidTitle(WaterStroke.Fluid fluid) {
        return switch (fluid) {
            case KEEP -> "Keep";
            case WATER -> "Set to water";
            case LAVA -> "Set to lava";
        };
    }

    // ---- menus and the default water level ----

    @Override
    protected void addSettings(JPopupMenu menu) {
        Dimension dimension = viewDimension();
        menu.add(item("Set default water level...", "WaterBrush.SetDefaultWaterLevel",
                DefaultWaterLevel.isEditable(dimension),
                dimension == null ? "Open a world first" : "This dimension has no default water level",
                this::openDefaultWaterLevel));
    }

    JPopupMenu fluidMenu() {
        var menu = new JPopupMenu();
        var group = new ButtonGroup();
        for (WaterStroke.Fluid choice : WaterStroke.Fluid.values()) {
            var item = new JRadioButtonMenuItem(fluidTitle(choice), choice == fluid);
            item.setName("WaterBrush.Fluid." + choice.name());
            item.setToolTipText(switch (choice) {
                case KEEP -> "<html>Water stays water and lava stays lava.<br>"
                        + "Positions the stroke makes wet get the fluid where the stroke starts:<br>"
                        + "a lava lake grows with lava, a lake with water.</html>";
                case WATER -> "<html>Every position the brush leaves wet becomes water, lava included.<br>"
                        + "Positions the stroke makes wet get water.</html>";
                case LAVA -> "<html>Every position the brush leaves wet becomes lava, water included.<br>"
                        + "Positions the stroke makes wet get lava.</html>";
            });
            item.addActionListener(event -> setFluid(choice));
            group.add(item);
            menu.add(item);
        }
        return menu;
    }

    /**
     * Tool > Set default water level: the operation panel below the toolbar.
     */
    void openDefaultWaterLevel() {
        Dimension dimension = viewDimension();
        if (!DefaultWaterLevel.isEditable(dimension))
            return;
        int current = DefaultWaterLevel.of(dimension);
        var level = OverlayStyle.spinner(new JSpinner(
                new SpinnerNumberModel(current, dimension.getMinHeight(), dimension.getMaxHeight() - 1, 1)));
        level.setName("WaterBrush.DefaultLevel");
        var move = new JCheckBox("Move the water along");
        move.setName("WaterBrush.MoveWater");
        move.setToolTipText("Raising: every position gets at least the new level. "
                + "Lowering: water at exactly the old level goes down to the new one.");
        // left-aligned like the City Tool's panels: the last column takes the spare
        // width
        var controls = new JPanel(new GridBagLayout());
        var cell = new GridBagConstraints();
        cell.anchor = GridBagConstraints.WEST;
        cell.insets = new Insets(2, 0, 2, 8);
        controls.add(new JLabel("Default water level"), cell);
        cell.gridx = 1;
        cell.weightx = 1;
        controls.add(level, cell);
        cell.gridx = 0;
        cell.gridy = 1;
        cell.gridwidth = 2;
        controls.add(move, cell);
        var note = OverlayStyle.label(new JLabel("<html><div style='width:240px'>Ctrl + Z takes back moved water, "
                + "not the default water level. Lava at the old level moves too.</div></html>"), true);
        note.setFont(OverlayStyle.font(Font.PLAIN, 13f));
        Runnable apply = () -> {
            OperationPanel.commitSpinnerEdits(level);
            applyDefaultWaterLevel((Integer) level.getValue(), move.isSelected());
        };
        var number = new TypedNumber("default water level", "Default water level", "Y ", true,
                () -> (Integer) level.getValue(), typed -> level.setValue(
                        (int) Math.clamp(Math.round(typed), dimension.getMinHeight(), dimension.getMaxHeight() - 1)));
        openOperation(OperationPanel.create("WaterBrush", "Set default water level",
                "The level WorldPainter gives new tiles, restores with the Sponge and builds beaches against. "
                        + "Existing water stays where it is unless you move it along.",
                controls, note, this::closeOperation, apply), number, apply);
    }

    /**
     * Sets the default water level; moving the water along runs over every tile,
     * behind WorldPainter's progress dialog, and ends one undo step.
     */
    void applyDefaultWaterLevel(int level, boolean moveWater) {
        Dimension dimension = getDimension();
        int old = DefaultWaterLevel.of(dimension);
        closeOperation();
        DefaultWaterLevel.set(dimension, level);
        if (moveWater && level != old) {
            ProgressDialog.executeTask(window(), new ProgressTask<Void>() {
                @Override
                public String getName() {
                    return "Moving the water to Y " + level;
                }

                @Override
                public Void execute(ProgressReceiver progress) throws ProgressReceiver.OperationCancelled {
                    DefaultWaterLevel.moveWater(dimension, old, level, progress);
                    return null;
                }
            }, ProgressDialog.NOT_CANCELABLE);
            dimension.armSavePoint();
        }
        // a target that still was the default follows it
        if (target() == old)
            setTarget(level);
        showMessage("Default water level: Y " + level);
    }

    // ---- HUD texts ----

    /**
     * What the mouse is over, as "Depth 3 Water 77 Terrain 74" ("Lava 77" for lava,
     * no surface when dry).
     */
    @Override
    protected String readout(Dimension dimension, int x, int y) {
        int terrain = dimension.getIntHeightAt(x, y), level = dimension.getWaterLevelAt(x, y);
        if (level <= terrain)
            return "Depth 0   Terrain " + terrain;
        String fluid = dimension.getBitLayerValueAt(FloodWithLava.INSTANCE, x, y) ? "Lava" : "Water";
        return "Depth " + (level - terrain) + "   " + fluid + " " + level + "   Terrain " + terrain;
    }

    @Override
    protected List<String> modeExplanation() {
        String to = autoTarget() ? "the surface where the stroke starts" : targetText();
        return switch (mode()) {
            case RAISE_LOWER ->
                List.of("Left drag: raise water from the surface here", "Right drag: lower it from the surface here");
            case FLATTEN -> List.of("Left drag: flatten water to " + to);
            case FLATTEN_UP_DOWN -> List.of("Left drag: raise water to " + to, "Right drag: lower water to " + to);
            case SET_DEPTH ->
                List.of("Left drag: set water " + depth() + " deep above the terrain", "Right drag: remove the water");
        };
    }
}

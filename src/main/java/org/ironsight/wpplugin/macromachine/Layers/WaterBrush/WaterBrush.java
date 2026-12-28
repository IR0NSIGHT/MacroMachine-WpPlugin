package org.ironsight.wpplugin.macromachine.Layers.WaterBrush;

import static org.ironsight.wpplugin.macromachine.i18n.Texts.tr;

import java.awt.*;
import java.util.List;
import javax.swing.*;
import org.ironsight.wpplugin.macromachine.Gui.HelpCatalog;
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
    /** The order is Tab's cycle. */
    enum Mode implements BrushMode {
        RAISE_LOWER(tr("waterBrush.mode.raiseLower"), tr("waterBrush.mode.raiseLower.tooltip")), FLATTEN(
                tr("waterBrush.mode.flatten"), tr("waterBrush.mode.flatten.tooltip")), FLATTEN_UP_DOWN(
                        tr("waterBrush.mode.flattenUpDown"), tr("waterBrush.mode.flattenUpDown.tooltip")), SET_DEPTH(
                                tr("waterBrush.mode.setDepth"), tr("waterBrush.mode.setDepth.tooltip"));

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

    private static final String NAME = tr("waterBrush.name");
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
    private final TypedNumber depthNumber = new TypedNumber(tr("waterBrush.depth.noun"), tr("waterBrush.depth.label"),
            "", true, this::depth, blocks -> setDepth((int) Math.clamp(Math.round(blocks), 0, maxDepth())));
    /** The running stroke; null between strokes and while picking the target. */
    private WaterStroke stroke;

    private final PathTool.DropdownButton fluidButton = new PathTool.DropdownButton(fluidText());
    private final JPanel optionsPanel = new StandardOptionsPanel(NAME, tr("waterBrush.options"));

    public WaterBrush() {
        super("WaterBrush", NAME, tr("waterBrush.description"), "macromachine-water-brush", Mode.RAISE_LOWER, true,
                "/icons/droplets.svg");
        setAutoTooltip(tr("waterBrush.auto.tooltip"));
        fluidButton.setName("WaterBrush.FluidMenu");
        fluidButton.setToolTipText(tr("waterBrush.fluid.tooltip"));
        addDropdown(fluidButton, this::fluidMenu);
    }

    @Override
    public JPanel getOptionsPanel() {
        return optionsPanel;
    }

    @Override
    protected void showHelp() {
        HelpCatalog.WATER.createDialog(null).setVisible(true);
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
            problem = "waterBrush.noEffect.belowTerrain";
        else if (mode() == Mode.FLATTEN_UP_DOWN && !inverse && goal <= here)
            problem = wet ? "waterBrush.noEffect.notAboveWater" : "waterBrush.noEffect.notAboveTerrain";
        else if (mode() == Mode.FLATTEN_UP_DOWN && inverse && goal >= here)
            problem = wet ? "waterBrush.noEffect.notBelowWater" : "waterBrush.noEffect.dry";
        else
            return;
        showMessage(tr(problem, goal, here));
    }

    /**
     * Ctrl + left click in Set depth: the water depth there (0 on dry land) becomes
     * the depth.
     */
    private void pickDepth(Dimension dimension, int x, int y) {
        int terrain = dimension.getIntHeightAt(x, y);
        setDepth(Positions.isWet(dimension, x, y) ? dimension.getWaterLevelAt(x, y) - terrain : 0);
        showMessage(tr("waterBrush.depth.picked", depth()));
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
        return mode() == Mode.SET_DEPTH ? tr("waterBrush.depth.value", depth()) : super.valueText();
    }

    @Override
    protected String valueTooltip() {
        return mode() == Mode.SET_DEPTH ? tr("waterBrush.depth.tooltip") : super.valueTooltip();
    }

    private String fluidText() {
        return tr("waterBrush.fluid.value", fluidTitle(fluid));
    }

    private static String fluidTitle(WaterStroke.Fluid fluid) {
        return switch (fluid) {
            case KEEP -> tr("waterBrush.fluid.keep");
            case WATER -> tr("waterBrush.fluid.water");
            case LAVA -> tr("waterBrush.fluid.lava");
        };
    }

    // ---- menus and the default water level ----

    @Override
    protected void addSettings(JPopupMenu menu) {
        Dimension dimension = viewDimension();
        menu.add(item(tr("waterBrush.defaultLevel.menu"), "WaterBrush.SetDefaultWaterLevel",
                DefaultWaterLevel.isEditable(dimension),
                dimension == null ? tr("common.openWorldFirst") : tr("waterBrush.defaultLevel.none"),
                this::openDefaultWaterLevel));
    }

    JPopupMenu fluidMenu() {
        var menu = new JPopupMenu();
        var group = new ButtonGroup();
        for (WaterStroke.Fluid choice : WaterStroke.Fluid.values()) {
            var item = new JRadioButtonMenuItem(fluidTitle(choice), choice == fluid);
            item.setName("WaterBrush.Fluid." + choice.name());
            item.setToolTipText(switch (choice) {
                case KEEP -> tr("waterBrush.fluid.keep.tooltip");
                case WATER -> tr("waterBrush.fluid.water.tooltip");
                case LAVA -> tr("waterBrush.fluid.lava.tooltip");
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
        var move = new JCheckBox(tr("waterBrush.defaultLevel.move"));
        move.setName("WaterBrush.MoveWater");
        move.setToolTipText(tr("waterBrush.defaultLevel.move.tooltip"));
        // left-aligned like the City Tool's panels: the last column takes the spare
        // width
        var controls = new JPanel(new GridBagLayout());
        var cell = new GridBagConstraints();
        cell.anchor = GridBagConstraints.WEST;
        cell.insets = new Insets(2, 0, 2, 8);
        controls.add(new JLabel(tr("waterBrush.defaultLevel.label")), cell);
        cell.gridx = 1;
        cell.weightx = 1;
        controls.add(level, cell);
        cell.gridx = 0;
        cell.gridy = 1;
        cell.gridwidth = 2;
        controls.add(move, cell);
        var note = OverlayStyle.label(new JLabel(tr("waterBrush.defaultLevel.note")), true);
        note.setFont(OverlayStyle.font(Font.PLAIN, 13f));
        Runnable apply = () -> {
            OperationPanel.commitSpinnerEdits(level);
            applyDefaultWaterLevel((Integer) level.getValue(), move.isSelected());
        };
        var number = new TypedNumber(tr("waterBrush.defaultLevel.noun"), tr("waterBrush.defaultLevel.label"), "Y ",
                true, () -> (Integer) level.getValue(), typed -> level.setValue(
                        (int) Math.clamp(Math.round(typed), dimension.getMinHeight(), dimension.getMaxHeight() - 1)));
        openOperation(
                OperationPanel.create("WaterBrush", tr("waterBrush.defaultLevel.title"),
                        tr("waterBrush.defaultLevel.description"), controls, note, this::closeOperation, apply),
                number, apply);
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
                    return tr("waterBrush.defaultLevel.moving", level);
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
        showMessage(tr("waterBrush.defaultLevel.set", level));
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
            return tr("waterBrush.readout.dry", terrain);
        boolean lava = dimension.getBitLayerValueAt(FloodWithLava.INSTANCE, x, y);
        return tr(lava ? "waterBrush.readout.lava" : "waterBrush.readout.water", level - terrain, level, terrain);
    }

    @Override
    protected List<String> modeExplanation() {
        String to = autoTarget() ? tr("waterBrush.to.auto") : targetText();
        return switch (mode()) {
            case RAISE_LOWER -> List.of(tr("waterBrush.hint.raise"), tr("waterBrush.hint.lower"));
            case FLATTEN -> List.of(tr("waterBrush.hint.flatten", to));
            case FLATTEN_UP_DOWN -> List.of(tr("waterBrush.hint.raiseTo", to), tr("waterBrush.hint.lowerTo", to));
            case SET_DEPTH -> List.of(tr("waterBrush.hint.depth", depth()), tr("waterBrush.hint.remove"));
        };
    }
}

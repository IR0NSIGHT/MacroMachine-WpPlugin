package org.ironsight.wpplugin.macromachine.Layers.WaterBrush;

import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.beans.PropertyVetoException;
import java.util.List;
import java.util.Locale;
import javax.swing.*;
import org.ironsight.wpplugin.macromachine.Gui.HelpDialog;
import org.ironsight.wpplugin.macromachine.Gui.HelpDialog.HelpItem;
import org.ironsight.wpplugin.macromachine.Gui.MapToolOverlay;
import org.ironsight.wpplugin.macromachine.Gui.OperationPanel;
import org.ironsight.wpplugin.macromachine.Gui.OverlayStyle;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.NumericInput;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.PathTool;
import org.pepsoft.util.ProgressReceiver;
import org.pepsoft.util.swing.ProgressDialog;
import org.pepsoft.util.swing.ProgressTask;
import org.pepsoft.worldpainter.Dimension;
import org.pepsoft.worldpainter.WorldPainterView;
import org.pepsoft.worldpainter.brushes.Brush;
import org.pepsoft.worldpainter.layers.FloodWithLava;
import org.pepsoft.worldpainter.operations.AbstractBrushOperation;
import org.pepsoft.worldpainter.operations.StandardOptionsPanel;

/**
 * Paints water with WorldPainter's brush. Raise/Lower raises or lowers the
 * water from the surface under the cursor, like Raise Pyramid raises terrain
 * from the height under it; Flatten pulls the water surface to a target height.
 * Its settings live in a HUD on the map, like the Path and City Tools.
 */
public class WaterBrush extends AbstractBrushOperation implements KeyEventDispatcher
{
    public static final String HELP_TITLE = "Water Brush";
    public static final String HELP_EXPLANATION = """
            Use the Water Brush to paint water with WorldPainter's brush, radius, intensity and filter. Raise/Lower raises or lowers the water from the surface under the cursor (the terrain, if dry), so it stays level with that point. Flatten pulls the water surface to a target height; Flatten up/down only raises or only lowers it to the target.
            """;
    public static final List<HelpItem> HELP_ITEMS = List.of(new HelpItem("Left click / drag",
            "Raise/Lower: raise the water from the surface under the cursor. Flatten: pull the water surface to the target. Flatten up/down: raise it to the target"),
            new HelpItem("Right click / drag",
                    "Raise/Lower: lower the water from the surface under the cursor. Flatten: nothing. Flatten up/down: lower it to the target"),
            new HelpItem("Ctrl + left click",
                    "Flatten modes: pick the target (the terrain height on dry land; on water choose terrain height or water surface). Turns Auto off"),
            new HelpItem("Tab / Mode menu (top left)", "Cycle the modes: Raise/Lower, Flatten, Flatten up/down"),
            new HelpItem("Type a number",
                    "Flatten modes: the target height (digit keys then type instead of setting WorldPainter's intensity); with Set default water level open: the new level. Enter confirms, Esc restores, a stroke keeps the typed target"),
            new HelpItem("Target button", "Click it to type the target"),
            new HelpItem("Auto",
                    "Each Flatten stroke takes the water surface (on dry land the terrain) where it starts as its target"),
            new HelpItem("Fluid menu",
                    "Keep: water stays water, lava stays lava, new water takes the fluid where the stroke starts. Water / Lava: make the brushed water that fluid"),
            new HelpItem("Water > Set default water level...",
                    "Change the dimension's default water level; optionally move the water at that level along (Ctrl + Z takes back the water, not the setting)"),
            new HelpItem("Ctrl + Z", "Takes back a whole stroke: each stroke is one undo step"),
            new HelpItem("Dry land", "Water lowered to the terrain is removed completely, lava included"),
            new HelpItem("Off the map", "A stroke that starts off the map beeps and paints nothing"));

    /** The order is Tab's cycle. */
    enum Mode {
        /** Raise or lower from the surface under the cursor. */
        RAISE_LOWER("Raise/Lower"),
        /** Left pulls the surface up or down to the target; right does nothing. */
        FLATTEN("Flatten"),
        /** Left only raises to the target, right only lowers to it. */
        FLATTEN_UP_DOWN("Flatten up/down");

        final String title;

        Mode(String title) {
            this.title = title;
        }

        Mode next() {
            return values()[(ordinal() + 1) % values().length];
        }

        boolean flattens() {
            return this != RAISE_LOWER;
        }
    }

    private static final String NAME = "Water Brush";
    private static final int INFO_MS = 2400;
    /**
     * Target bounds while no dimension is in the view (a 1.18+ Java world's
     * heights).
     */
    private static final int DEFAULT_MIN_TARGET = -64, DEFAULT_MAX_TARGET = 319;

    private Mode mode = Mode.RAISE_LOWER;
    private WaterStroke.Fluid fluid = WaterStroke.Fluid.KEEP;
    /**
     * Flatten's target height; null until the tool first meets a dimension, then
     * that dimension's default water level. Kept until WorldPainter closes.
     */
    private Integer target;
    /** The running stroke; null between strokes and while picking the target. */
    private WaterStroke stroke;

    private WorldPainterView overlayView;
    /** The map block under the mouse, or null when the mouse is not on the map. */
    private Point cursorWorld;
    private JPanel operationPanel;
    /** The open panel's default water level field and its Apply. */
    private JSpinner defaultLevelField;
    private Runnable applyOperation;
    /**
     * A number being typed over the map, what it edits (the Flatten target, or the
     * open panel's default water level field) and the value before.
     */
    private NumericInput typing;
    private boolean typingTarget;
    private int typingRevert;
    /** Auto before typing the target: Escape restores it with the target. */
    private boolean typingAuto;

    private final PathTool.DropdownButton waterButton = new PathTool.DropdownButton("Water");
    private final PathTool.DropdownButton modeButton = new PathTool.DropdownButton(modeText());
    private final PathTool.DropdownButton fluidButton = new PathTool.DropdownButton(fluidText());
    /**
     * Shows the target; a click, or typing a number over the map, edits it, as in
     * the other map tools.
     */
    private final JButton targetButton = new JButton();
    private final JToggleButton autoButton = new JToggleButton("Auto");
    private final WaterOverlay overlay = new WaterOverlay();
    private final JPanel optionsPanel = new StandardOptionsPanel(NAME, """
            <ul><li>Left-click: Raise/Lower raises the water; Flatten pulls it to the target; \
            Flatten up/down raises it to the target
            <li>Right-click: Raise/Lower lowers the water; Flatten does nothing; \
            Flatten up/down lowers it to the target
            <li>Ctrl + left click (Flatten modes) picks the target
            <li>Tab cycles Raise/Lower, Flatten and Flatten up/down
            <li>Mode, fluid and target are on the map; the box at its bottom right lists the keys</ul>""");

    private final MouseAdapter mapMouse = new MouseAdapter() {
        @Override
        public void mouseMoved(MouseEvent event) {
            track(event);
        }

        @Override
        public void mouseDragged(MouseEvent event) {
            track(event);
        }

        @Override
        public void mouseExited(MouseEvent event) {
            // moving onto a HUD control also fires an exit; only leaving the view counts
            if (overlayView != null && !new Rectangle(overlayView.getSize()).contains(event.getPoint())) {
                cursorWorld = null;
                overlay.repaint();
            }
        }

        private void track(MouseEvent event) {
            if (overlayView == null)
                return;
            cursorWorld = overlayView.viewToWorld(event.getPoint());
            overlay.repaint();
        }
    };
    private final ComponentAdapter resizeListener = new ComponentAdapter() {
        @Override
        public void componentResized(ComponentEvent event) {
            resizeOverlay();
        }
    };

    public WaterBrush() {
        super(NAME, "Raise, lower or flatten water with the brush", 100, "macromachine-water-brush");
        waterButton.setName("WaterBrush.WaterMenu");
        waterButton.setToolTipText("Default water level of the dimension, help");
        waterButton.addActionListener(event -> {
            if (waterButton.isShowing())
                OverlayStyle.popup(waterMenu()).show(waterButton, 0, waterButton.getHeight());
        });
        modeButton.setName("WaterBrush.ModeMenu");
        modeButton.setToolTipText("Raise/Lower, Flatten or Flatten up/down (Tab cycles them)");
        modeButton.addActionListener(event -> {
            if (modeButton.isShowing())
                OverlayStyle.popup(modeMenu()).show(modeButton, 0, modeButton.getHeight());
        });
        fluidButton.setName("WaterBrush.FluidMenu");
        fluidButton.setToolTipText("What the brushed water becomes: keep its type, water or lava");
        fluidButton.addActionListener(event -> {
            if (fluidButton.isShowing())
                OverlayStyle.popup(fluidMenu()).show(fluidButton, 0, fluidButton.getHeight());
        });
        autoButton.setName("WaterBrush.AutoTarget");
        autoButton.setToolTipText(
                "Each stroke takes the water surface (on dry land the terrain) where it starts as its target");
        autoButton.addActionListener(event -> overlay.repaint());
        targetButton.setName("WaterBrush.Target");
        targetButton.setToolTipText(
                "The height Flatten pulls the water surface to: click or type a number over the map, or Ctrl + left click the map to pick it");
        targetButton.addActionListener(event -> typeTarget());
        for (AbstractButton button : List.of(waterButton, modeButton, fluidButton, targetButton, autoButton)) {
            OverlayStyle.button(button);
            button.setFocusable(false);
        }
        showTarget();
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(this);
    }

    @Override
    public JPanel getOptionsPanel() {
        return optionsPanel;
    }

    // ---- painting ----

    @Override
    protected void tick(int centreX, int centreY, boolean inverse, boolean first, float dynamicLevel) {
        Dimension dimension = getDimension();
        if (dimension == null)
            return; // probably some kind of race condition, as in WorldPainter's own brushes
        boolean onMap = WaterStroke.hasTile(dimension, centreX, centreY);
        if (first) {
            stroke = null;
            if (typing != null && typingTarget)
                endTyping(); // painting keeps the typed target, as a left click does in the Path Tool
            if (!onMap) {
                Toolkit.getDefaultToolkit().beep(); // as WorldPainter's Flatten: no stroke starts off the map
                return;
            }
            if (mode.flattens() && isCtrlDown() && !inverse) {
                pickTarget(dimension, centreX, centreY);
                return; // the rest of this press paints nothing
            }
            if (mode == Mode.FLATTEN && inverse)
                return; // right click does nothing in Flatten, not even Auto's target
            if (mode.flattens()) {
                if (autoButton.isSelected())
                    setTarget(WaterStroke.surfaceOrTerrain(dimension, centreX, centreY));
                else
                    warnIfNoEffect(dimension, centreX, centreY, inverse);
            }
            stroke = new WaterStroke(dimension, fluid, WaterStroke.lavaAt(dimension, centreX, centreY));
        }
        // Raise/Lower moves from the surface under the cursor: off the map there is
        // none
        if (stroke == null || (mode == Mode.RAISE_LOWER && !onMap))
            return;
        dimension.setEventsInhibited(true);
        try {
            int radius = getEffectiveRadius();
            if (mode == Mode.RAISE_LOWER) {
                // the Height tool's rate: (2 x intensity)^2 blocks per tick, from the surface
                // under the cursor (like Raise Pyramid)
                float blocks = (float) Math.pow(dynamicLevel * getLevel() * 2, 2.0);
                float level = stroke.raiseLowerLevel(centreX, centreY, blocks, inverse);
                var direction = inverse ? WaterStroke.Direction.DOWN : WaterStroke.Direction.UP;
                for (int x = centreX - radius; x <= centreX + radius; x++)
                    for (int y = centreY - radius; y <= centreY + radius; y++) {
                        // includes WorldPainter's brush filter, as for the Height tool
                        float strength = getFullStrength(centreX, centreY, x, y);
                        if (strength > 0f)
                            stroke.flatten(x, y, strength, level, direction);
                    }
            } else {
                var direction = mode == Mode.FLATTEN
                        ? WaterStroke.Direction.BOTH
                        : inverse ? WaterStroke.Direction.DOWN : WaterStroke.Direction.UP;
                int goal = target();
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
        overlay.repaint();
    }

    @Override
    protected void finished() {
        stroke = null;
    }

    /**
     * A Flatten stroke whose target cannot change the water where it starts says
     * so, instead of silently painting nothing.
     */
    private void warnIfNoEffect(Dimension dimension, int x, int y, boolean inverse) {
        int goal = target(), terrain = dimension.getIntHeightAt(x, y);
        boolean wet = WaterStroke.isWet(dimension, x, y);
        int here = wet ? dimension.getWaterLevelAt(x, y) : terrain;
        String problem;
        if (mode == Mode.FLATTEN && !wet && goal <= terrain)
            problem = "is below the terrain here (Y " + terrain + ")";
        else if (mode == Mode.FLATTEN_UP_DOWN && !inverse && goal <= here)
            problem = "is not above the " + (wet ? "water" : "terrain") + " here (Y " + here + ")";
        else if (mode == Mode.FLATTEN_UP_DOWN && inverse && goal >= here)
            problem = wet ? "is not below the water here (Y " + here + ")" : "has no water to lower here";
        else
            return;
        overlay.showTransientInfoText("Target: Y " + goal + " " + problem, INFO_MS);
    }

    /**
     * Ctrl + left click in the Flatten modes: the terrain height on dry land
     * becomes the target; on water a menu at the click offers the terrain height or
     * the water surface.
     */
    private void pickTarget(Dimension dimension, int x, int y) {
        int terrain = dimension.getIntHeightAt(x, y);
        if (!WaterStroke.isWet(dimension, x, y)) {
            pick(terrain, "terrain");
            return;
        }
        int surface = dimension.getWaterLevelAt(x, y);
        WorldPainterView view = overlayView;
        if (view == null)
            return;
        Point at = view.worldToView(x, y);
        SwingUtilities.invokeLater(() -> {
            interrupt(); // the menu takes the mouse release: end the press here
            var menu = new JPopupMenu();
            menu.add(item("Terrain: Y " + terrain, "WaterBrush.PickTerrain", true, null,
                    () -> pick(terrain, "terrain")));
            menu.add(item("Water surface: Y " + surface, "WaterBrush.PickSurface", true, null,
                    () -> pick(surface, "water surface")));
            if (view.isShowing())
                OverlayStyle.popup(menu).show(view, at.x, at.y);
        });
    }

    /**
     * A picked target is meant for the following strokes, like a typed one: Auto
     * goes off.
     */
    void pick(int height, String what) {
        setTarget(height);
        setAutoTarget(false);
        overlay.showTransientInfoText("Flatten target: Y " + target() + " (" + what + ")", INFO_MS);
    }

    // ---- settings ----

    void setMode(Mode mode) {
        this.mode = mode;
        if (typingTarget && !mode.flattens())
            endTyping();
        modeButton.setContent(modeText(), null);
        overlay.refresh();
        overlay.showTransientInfoText(mode.title, INFO_MS);
    }

    Mode mode() {
        return mode;
    }

    void setFluid(WaterStroke.Fluid fluid) {
        this.fluid = fluid;
        fluidButton.setContent(fluidText(), null);
        overlay.refresh();
    }

    void setAutoTarget(boolean auto) {
        autoButton.setSelected(auto);
        overlay.repaint();
    }

    boolean autoTarget() {
        return autoButton.isSelected();
    }

    /** Sets the target (clamped to the dimension's heights) and shows it. */
    void setTarget(int height) {
        target = Math.clamp(height, minTarget(), maxTarget());
        showTarget();
        overlay.refresh(); // the display's width may change
    }

    /**
     * The target in the toolbar; while it is typed, the header shows the typed
     * text.
     */
    private void showTarget() {
        targetButton.setText("Target: Y " + target());
    }

    /** The target, within the heights of the dimension now in the view. */
    int target() {
        return target != null ? Math.clamp(target, minTarget(), maxTarget()) : DefaultWaterLevel.FALLBACK;
    }

    /** The dimension in the view, or null without a view. */
    private Dimension viewDimension() {
        return getView() == null ? null : getDimension();
    }

    private int minTarget() {
        Dimension dimension = viewDimension();
        return dimension == null ? DEFAULT_MIN_TARGET : dimension.getMinHeight();
    }

    private int maxTarget() {
        Dimension dimension = viewDimension();
        return dimension == null ? DEFAULT_MAX_TARGET : dimension.getMaxHeight() - 1;
    }

    private String modeText() {
        return "Mode: " + mode.title;
    }

    private String fluidText() {
        return "Fluid: " + switch (fluid) {
            case KEEP -> "Keep";
            case WATER -> "Water";
            case LAVA -> "Lava";
        };
    }

    /**
     * The first dimension the tool meets sets the target to its default water
     * level.
     */
    private void syncDimension() {
        Dimension dimension = viewDimension();
        if (dimension != null && target == null)
            setTarget(DefaultWaterLevel.of(dimension));
    }

    /** The brush info below the toolbar follows WorldPainter's intensity... */
    @Override
    public void setLevel(float level) {
        super.setLevel(level);
        if (overlay != null) // null while WorldPainter's constructor sets the first level
            overlay.repaint();
    }

    /** ...and its radius and brush. */
    @Override
    protected void brushChanged(Brush brush) {
        super.brushChanged(brush);
        if (overlay != null)
            overlay.repaint();
    }

    // ---- menus and the default water level ----

    JPopupMenu waterMenu() {
        var menu = new JPopupMenu();
        Dimension dimension = getView() == null ? null : getDimension();
        menu.add(item("Set default water level...", "WaterBrush.SetDefaultWaterLevel",
                DefaultWaterLevel.isEditable(dimension),
                dimension == null ? "Open a world first" : "This dimension has no default water level",
                this::openDefaultWaterLevel));
        menu.addSeparator();
        menu.add(item("Help...", "WaterBrush.Help", true, null,
                () -> new HelpDialog(null, HELP_TITLE, HELP_EXPLANATION, HELP_ITEMS).setVisible(true)));
        return menu;
    }

    JPopupMenu modeMenu() {
        var menu = new JPopupMenu();
        var group = new ButtonGroup();
        for (Mode choice : Mode.values()) {
            var item = new JRadioButtonMenuItem(choice.title, choice == mode);
            item.setName("WaterBrush.Mode." + choice.name());
            item.setToolTipText(switch (choice) {
                case RAISE_LOWER -> "Raise or lower the water from the surface under the cursor";
                case FLATTEN -> "Left click pulls the water surface up or down to the target; right click does nothing";
                case FLATTEN_UP_DOWN -> "Left click only raises the water to the target, right click only lowers it";
            });
            item.addActionListener(event -> setMode(choice));
            group.add(item);
            menu.add(item);
        }
        return menu;
    }

    JPopupMenu fluidMenu() {
        var menu = new JPopupMenu();
        var group = new ButtonGroup();
        for (WaterStroke.Fluid choice : WaterStroke.Fluid.values()) {
            String text = switch (choice) {
                case KEEP -> "Keep (water stays water, lava stays lava)";
                case WATER -> "Water";
                case LAVA -> "Lava";
            };
            var item = new JRadioButtonMenuItem(text, choice == fluid);
            item.setName("WaterBrush.Fluid." + choice.name());
            item.addActionListener(event -> setFluid(choice));
            group.add(item);
            menu.add(item);
        }
        return menu;
    }

    /** Water > Set default water level: the operation panel below the toolbar. */
    void openDefaultWaterLevel() {
        Dimension dimension = getView() == null ? null : getDimension();
        if (!DefaultWaterLevel.isEditable(dimension))
            return;
        closeOperation();
        int current = DefaultWaterLevel.of(dimension);
        var level = OverlayStyle.spinner(new JSpinner(
                new SpinnerNumberModel(current, dimension.getMinHeight(), dimension.getMaxHeight() - 1, 1)));
        level.setName("WaterBrush.DefaultLevel");
        defaultLevelField = level;
        var move = new JCheckBox("Move the water along");
        move.setName("WaterBrush.MoveWater");
        move.setToolTipText("Raising: every column gets at least the new level. "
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
        operationPanel = OperationPanel.create("WaterBrush", "Set default water level",
                "The level WorldPainter gives new tiles, restores with the Sponge and builds beaches against. "
                        + "Existing water stays where it is unless you move it along.",
                controls, note, this::closeOperation, apply);
        applyOperation = apply;
        overlay.showOperationPanel(operationPanel);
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
            ProgressDialog.executeTask(overlayView == null ? null : SwingUtilities.getWindowAncestor(overlayView),
                    new ProgressTask<Void>() {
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
        overlay.showTransientInfoText("Default water level: Y " + level, INFO_MS);
    }

    void closeOperation() {
        if (operationPanel == null)
            return;
        if (typing != null && !typingTarget)
            endTyping();
        overlay.hideOperationPanel(operationPanel);
        operationPanel = null;
        defaultLevelField = null;
        applyOperation = null;
        overlay.repaint();
    }

    JPanel operationPanel() {
        return operationPanel;
    }

    private static JMenuItem item(String text, String name, boolean enabled, String disabledHint, Runnable action) {
        var item = new JMenuItem(text);
        item.setName(name);
        item.setEnabled(enabled);
        if (!enabled)
            item.setToolTipText(disabledHint);
        item.addActionListener(event -> action.run());
        return item;
    }

    // ---- keys ----

    /**
     * Keys over the map, as in the Path Tool: typing a number edits the open
     * panel's default water level or, in the Flatten modes, the target (Enter
     * confirms, Escape restores); Enter / Escape apply / cancel the open panel,
     * also from its own field; Tab cycles the modes while no panel is open.
     */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (!isActive() || overlayView == null)
            return false;
        Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        int code = event.getKeyCode();
        boolean finishesPanel = operationPanel != null && event.getID() == KeyEvent.KEY_PRESSED
                && (code == KeyEvent.VK_ENTER || code == KeyEvent.VK_ESCAPE);
        if (finishesPanel && focus != null && SwingUtilities.isDescendingFrom(focus, operationPanel)) {
            finishOperation(code);
            return true;
        }
        if (focus != null && focus.isShowing() && !PathTool.allowsMapShortcut(overlayView, focus))
            return false;
        if (typing != null) {
            if (event.getID() == KeyEvent.KEY_TYPED)
                return true; // typed characters belong to the number
            return event.getID() != KeyEvent.KEY_PRESSED || handleTyping(event);
        }
        if (finishesPanel) {
            finishOperation(code);
            return true;
        }
        if (event.getID() != KeyEvent.KEY_PRESSED)
            return event.getID() == KeyEvent.KEY_TYPED && event.getKeyChar() == '\t' && cursorWorld != null
                    && operationPanel == null;
        if (cursorWorld == null || event.isControlDown() || event.isAltDown() || event.isMetaDown())
            return false;
        if (NumericInput.startsTyping(code, event.getKeyChar()) && (operationPanel != null || mode.flattens())) {
            startTyping(operationPanel == null);
            return handleTyping(event);
        }
        if (code == KeyEvent.VK_TAB && !event.isShiftDown() && operationPanel == null) {
            setMode(mode.next());
            return true;
        }
        return false;
    }

    /** Enter applies the open panel, Escape cancels it. */
    private void finishOperation(int code) {
        if (code == KeyEvent.VK_ENTER)
            applyOperation.run();
        else
            closeOperation();
    }

    /**
     * The target button: start typing the target, as typing a digit over the map
     * does.
     */
    private void typeTarget() {
        if (typing != null && typingTarget)
            return;
        closeOperation();
        if (typing == null) {
            startTyping(true);
            overlay.refresh();
        }
    }

    private void startTyping(boolean target) {
        typing = new NumericInput();
        typingTarget = target;
        typingRevert = target ? target() : (Integer) defaultLevelField.getValue();
        typingAuto = autoButton.isSelected();
    }

    /**
     * One key while typing a number; other keys do nothing until Enter or Escape.
     */
    private boolean handleTyping(KeyEvent event) {
        int code = event.getKeyCode();
        if (code == KeyEvent.VK_ESCAPE) {
            cancelTyping();
            return true;
        }
        if (code == KeyEvent.VK_ENTER) {
            boolean panel = !typingTarget;
            endTyping();
            // Enter on the panel's number applies the panel, as in the Path Tool
            if (panel)
                applyOperation.run();
            return true;
        }
        if (typing.handleKey(code, event.getKeyChar(), event.isControlDown())) {
            setTyped(typedValue());
            // a typed target is meant for the following strokes
            if (typingTarget)
                autoButton.setSelected(false);
        }
        return true;
    }

    /** The number as typed, before it is kept within the allowed heights. */
    private long typedValue() {
        return Math.round(typing.edited() ? typing.apply(typingRevert) : typingRevert);
    }

    /**
     * The value being typed, live: the target, or the panel's field (within its
     * bounds).
     */
    private void setTyped(long value) {
        if (typingTarget) {
            setTarget((int) Math.clamp(value, minTarget(), maxTarget()));
            return;
        }
        var model = (SpinnerNumberModel) defaultLevelField.getModel();
        defaultLevelField.setValue((int) Math.clamp(value, (Integer) model.getMinimum(), (Integer) model.getMaximum()));
        overlay.repaint();
    }

    /** The value the typed number now sets: the target, or the panel's field. */
    private int typedResult() {
        return typingTarget ? target() : (Integer) defaultLevelField.getValue();
    }

    /** Escape: the value, and Auto, as before typing. */
    private void cancelTyping() {
        setTyped(typingRevert);
        if (typingTarget)
            autoButton.setSelected(typingAuto);
        endTyping();
    }

    private void endTyping() {
        typing = null;
        typingTarget = false;
        overlay.refresh();
    }

    // ---- HUD texts ----

    /**
     * What the mouse is over: depth, water surface and terrain height, or null off
     * the map.
     */
    static String readout(Dimension dimension, int x, int y) {
        if (!WaterStroke.hasTile(dimension, x, y))
            return null;
        int terrain = dimension.getIntHeightAt(x, y), level = dimension.getWaterLevelAt(x, y);
        if (level <= terrain)
            return "Dry · Depth: 0 · Terrain: Y " + terrain;
        String fluid = dimension.getBitLayerValueAt(FloodWithLava.INSTANCE, x, y) ? "Lava" : "Water";
        return fluid + " · Depth: " + (level - terrain) + " · Surface: Y " + level + " · Terrain: Y " + terrain;
    }

    /**
     * The number being typed, for the header at the top centre, with the height it
     * is kept to when out of range; null while not typing.
     */
    String header() {
        if (typing == null)
            return null;
        String text = (typingTarget ? "Flatten target: Y " : "Default water level: Y ")
                + typing.display(Integer.toString(typingRevert));
        int result = typedResult();
        return typedValue() == result ? text : text + " → Y " + result;
    }

    /**
     * How to use the tool right now, one line per action: the explanation at the
     * bottom right.
     */
    List<String> explanation() {
        if (typing != null)
            return typingTarget
                    ? List.of("Enter or a stroke: keep the target", "Esc: restore Y " + typingRevert)
                    : List.of("Enter: apply", "Esc: restore Y " + typingRevert);
        if (operationPanel != null)
            return List.of("Type a number: default water level", "Enter: apply · Esc: cancel");
        String tab = "Tab: " + mode.next().title;
        if (mode == Mode.RAISE_LOWER)
            return List.of("Left drag: raise water from the surface here", "Right drag: lower it from the surface here",
                    tab);
        String to = autoButton.isSelected() ? "the surface where the stroke starts" : "Y " + target();
        String target = "Type a number: target · Ctrl + left click: pick it";
        return mode == Mode.FLATTEN
                ? List.of("Left drag: flatten water to " + to, target, tab)
                : List.of("Left drag: raise water to " + to, "Right drag: lower water to " + to, target, tab);
    }

    String brushInfo() {
        return String.format(Locale.ROOT, "Radius %d · Intensity %d%%", getRadius(), Math.round(getLevel() * 100));
    }

    // ---- overlay lifecycle ----

    @Override
    protected void activate() throws PropertyVetoException {
        super.activate();
        attachOverlay();
    }

    @Override
    protected void deactivate() {
        if (typing != null)
            cancelTyping(); // an unfinished number does not survive switching tools
        closeOperation();
        detachOverlay();
        super.deactivate();
    }

    private void attachOverlay() {
        WorldPainterView view = getView();
        if (view == null || overlayView == view)
            return;
        detachOverlay();
        overlayView = view;
        overlay.setMapView(view);
        view.addComponentListener(resizeListener);
        view.addMouseListener(mapMouse);
        view.addMouseMotionListener(mapMouse);
        view.add(overlay);
        view.setComponentZOrder(overlay, 0);
        syncDimension();
        resizeOverlay();
        overlay.refresh();
        overlay.showOverlayText(NAME);
    }

    private void resizeOverlay() {
        if (overlayView != null)
            overlay.setBounds(0, 0, overlayView.getWidth(), overlayView.getHeight());
    }

    private void detachOverlay() {
        cursorWorld = null;
        overlay.clearOverlayText();
        overlay.clearInfoText();
        if (overlayView == null)
            return;
        overlayView.removeMouseListener(mapMouse);
        overlayView.removeMouseMotionListener(mapMouse);
        overlayView.removeComponentListener(resizeListener);
        overlayView.remove(overlay);
        overlayView.repaint();
        overlay.setMapView(null);
        overlayView = null;
    }

    /** Test and screenshot hook: the mouse is over this map block. */
    void hover(Point world) {
        cursorWorld = world;
        overlay.repaint();
    }

    /** Screenshot hook: drops the fading message (mode switched, target picked). */
    void clearMessage() {
        overlay.clearInfoText();
    }

    // ---- the floating HUD ----

    private class WaterOverlay extends MapToolOverlay
    {
        /**
         * Between groups of the toolbar, and around the HUD, as in the Path and City
         * Tools.
         */
        private static final int GAP = 8;
        /** Between buttons that belong together (the target and Auto). */
        private static final int PAIR_GAP = 4;

        /** Left edge of the toolbar and of the brush info below it. */
        private int toolbarLeft;
        /** Right edge of the brush info (painted, measured when painted). */
        private int brushInfoRight;

        WaterOverlay() {
            super(MapToolOverlay.overlayIcon("/icons/droplets.svg"));
            for (JComponent control : List.of(waterButton, modeButton, fluidButton, targetButton, autoButton))
                add(control);
        }

        /**
         * Buttons follow the mode: the target and Auto only show in the Flatten modes.
         */
        void refresh() {
            boolean flatten = mode.flattens();
            targetButton.setVisible(flatten);
            autoButton.setVisible(flatten);
            layoutToolbar();
        }

        private void layoutToolbar() {
            int height = waterButton.getPreferredSize().height;
            // two characters in from the left: WorldPainter draws an icon in the view's
            // top left corner
            toolbarLeft = GAP + 2 * waterButton.getFontMetrics(waterButton.getFont()).charWidth('M');
            int x = place(waterButton, toolbarLeft, height) + GAP;
            x = place(modeButton, x, height) + GAP;
            x = place(fluidButton, x, height) + GAP;
            if (mode.flattens()) {
                x = place(targetButton, x, height) + PAIR_GAP;
                place(autoButton, x, height);
            }
            for (PathTool.DropdownButton dropdown : List.of(waterButton, modeButton, fluidButton))
                dropdown.validate();
            layoutOperationPanel();
            repaint();
        }

        private int place(JComponent control, int x, int height) {
            control.setBounds(x, GAP, control.getPreferredSize().width, height);
            return x + control.getWidth();
        }

        int toolbarBottom() {
            return waterButton.getY() + waterButton.getHeight();
        }

        /** Operation panels go below the brush info. */
        @Override
        protected int operationPanelTop() {
            return toolbarBottom() + GAP + waterButton.getHeight() + GAP;
        }

        @Override
        public void setBounds(int x, int y, int width, int height) {
            super.setBounds(x, y, width, height);
            layoutToolbar();
        }

        /** Mouse-transparent like the base overlay, except over the HUD controls. */
        @Override
        public boolean contains(int x, int y) {
            if (operationPanelContains(x, y))
                return true;
            for (Component control : List.of(waterButton, modeButton, fluidButton, targetButton, autoButton))
                if (control.isVisible() && control.getBounds().contains(x, y))
                    return true;
            return false;
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (overlayView == null)
                return;
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                paintBrushInfo(g);
                String header = header();
                if (header != null)
                    paintHeader(g, header);
                paintExplanation(g, explanation());
                paintReadout(g);
            } finally {
                g.dispose();
            }
        }

        /** One box at the bottom right, its lines right-aligned. */
        private void paintExplanation(Graphics2D g, List<String> lines) {
            g.setFont(OverlayStyle.font(Font.PLAIN, 14f));
            FontMetrics metrics = g.getFontMetrics();
            int padding = 8, lineHeight = metrics.getHeight();
            int width = lines.stream().mapToInt(metrics::stringWidth).max().orElse(0) + 2 * padding;
            int height = lines.size() * lineHeight + padding;
            int x = getWidth() - width - GAP, y = getHeight() - height - GAP;
            // fading messages (mode switched, target picked) stay above the box
            setBottomReserve(height + 2 * GAP);
            OverlayStyle.paintSurface(g, x, y, width, height, OverlayStyle.SURFACE);
            g.setColor(OverlayStyle.TEXT);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                g.drawString(line, x + width - padding - metrics.stringWidth(line),
                        y + padding / 2 + i * lineHeight + metrics.getAscent());
            }
        }

        /**
         * Radius and intensity of WorldPainter's brush, below the toolbar (display
         * only).
         */
        private void paintBrushInfo(Graphics2D g) {
            g.setFont(OverlayStyle.font(Font.PLAIN, 14f));
            FontMetrics metrics = g.getFontMetrics();
            String text = brushInfo();
            int padding = 10, height = waterButton.getHeight(), y = toolbarBottom() + GAP;
            int width = metrics.stringWidth(text) + 2 * padding;
            OverlayStyle.paintSurface(g, toolbarLeft, y, width, height, OverlayStyle.SURFACE);
            g.setColor(OverlayStyle.TEXT_MUTED);
            g.drawString(text, toolbarLeft + padding, y + (height - metrics.getHeight()) / 2 + metrics.getAscent());
            brushInfoRight = toolbarLeft + width;
        }

        /** Blender-like header box at the top centre, below the toolbar. */
        private void paintHeader(Graphics2D g, String text) {
            g.setFont(OverlayStyle.font(Font.BOLD, 16.5f));
            FontMetrics metrics = g.getFontMetrics();
            int padding = 8;
            int width = metrics.stringWidth(text) + 2 * padding, height = metrics.getHeight() + padding;
            int x = Math.max((getWidth() - width) / 2, Math.max(brushInfoRight, operationPanelRight()) + GAP);
            int y = toolbarBottom() + GAP;
            OverlayStyle.paintSurface(g, x, y, width, height, OverlayStyle.SURFACE);
            g.setColor(OverlayStyle.TEXT);
            g.drawString(text, x + padding, y + padding / 2 + metrics.getAscent());
        }

        /**
         * Depth, surface and terrain under the mouse (the brush centre while painting).
         */
        private void paintReadout(Graphics2D g) {
            Point world = cursorWorld;
            Dimension dimension = getDimension();
            if (world == null || dimension == null)
                return;
            String text = readout(dimension, world.x, world.y);
            if (text == null)
                return;
            Point at = overlayView.worldToView(world.x, world.y);
            g.setFont(OverlayStyle.font(Font.PLAIN, 13f));
            FontMetrics metrics = g.getFontMetrics();
            int padding = 6;
            int width = metrics.stringWidth(text) + 2 * padding, height = metrics.getHeight() + padding;
            int x = Math.min(at.x + 18, getWidth() - width - GAP), y = Math.min(at.y + 22, getHeight() - height - GAP);
            OverlayStyle.paintSurface(g, x, y, width, height, OverlayStyle.SURFACE);
            g.setColor(OverlayStyle.TEXT);
            g.drawString(text, x + padding, y + padding / 2 + metrics.getAscent());
        }
    }
}

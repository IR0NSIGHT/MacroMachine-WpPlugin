package org.ironsight.wpplugin.macromachine.Layers.WaterBrush;

import static org.pepsoft.worldpainter.Constants.TILE_SIZE_BITS;

import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.beans.PropertyVetoException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import javax.swing.*;
import com.github.weisj.jsvg.SVGDocument;
import com.github.weisj.jsvg.parser.SVGLoader;
import org.ironsight.wpplugin.macromachine.Gui.HelpDialog;
import org.ironsight.wpplugin.macromachine.Gui.HelpDialog.HelpItem;
import org.ironsight.wpplugin.macromachine.Gui.MapToolOverlay;
import org.ironsight.wpplugin.macromachine.Gui.OperationPanel;
import org.ironsight.wpplugin.macromachine.Gui.OverlayStyle;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.NumericInput;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.PathTool;
import org.pepsoft.worldpainter.Dimension;
import org.pepsoft.worldpainter.WorldPainterView;
import org.pepsoft.worldpainter.layers.FloodWithLava;
import org.pepsoft.worldpainter.operations.AbstractBrushOperation;
import org.pepsoft.worldpainter.operations.StandardOptionsPanel;

/**
 * Paints water with WorldPainter's brush. Raise/Lower raises or lowers the water
 * from the surface under the cursor, like Raise Pyramid raises terrain from the
 * height under it; Flatten pulls the water surface to a target height.
 * Its settings live in a HUD on the map, like the Path and City Tools.
 */
public class WaterBrush extends AbstractBrushOperation implements KeyEventDispatcher
{
    public static final String HELP_TITLE = "Water Brush";
    public static final String HELP_EXPLANATION = """
            Use the Water Brush to paint water with WorldPainter's brush, radius, intensity and filter. Raise/Lower raises or lowers the water from the surface under the cursor (the terrain, if dry), so it stays level with that point. Flatten pulls the water surface to a target height.
            """;
    public static final List<HelpItem> HELP_ITEMS = List.of(
            new HelpItem("Left click / drag",
                    "Raise/Lower: raise the water from the surface under the cursor. Flatten: pull the water surface to the target (Raise/Lower to target: only raise)"),
            new HelpItem("Right click / drag",
                    "Raise/Lower: lower the water from the surface under the cursor. Flatten: nothing (Raise/Lower to target: only lower)"),
            new HelpItem("Ctrl + left click",
                    "Pick the Flatten target: the terrain height on dry land; on water choose terrain height or water surface"),
            new HelpItem("Tab", "Switch between Raise/Lower and Flatten"),
            new HelpItem("Type a number",
                    "Flatten: the target height; with Set default water level open: the new level. Enter confirms, Esc restores"),
            new HelpItem("Auto target",
                    "Each Flatten stroke takes the water surface (on dry land the terrain) where it starts as its target"),
            new HelpItem("Fluid menu", "Keep the fluid type, or make the brushed water water or lava"),
            new HelpItem("Water > Set default water level...",
                    "Change the dimension's default water level; optionally move the water at that level along (Ctrl+Z takes back the water, not the setting)"),
            new HelpItem("Dry land", "Water lowered to the terrain is removed completely, lava included"));

    enum Mode {
        RAISE_LOWER, FLATTEN
    }

    enum FlattenStyle {
        /** Left pulls the surface up or down to the target; right does nothing. */
        LEVEL,
        /** Left only raises to the target, right only lowers to it. */
        TOWARD_TARGET
    }

    private static final String NAME = "Water Brush";
    private static final int OVERLAY_ICON_SIZE = 256;
    private static final int INFO_MS = 2400;

    private Mode mode = Mode.RAISE_LOWER;
    private FlattenStyle flattenStyle = FlattenStyle.LEVEL;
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
    /** A number being typed over the map, the field it edits and that field's value before. */
    private NumericInput typing;
    private JSpinner typingField;
    private int typingRevert;

    private final PathTool.DropdownButton waterButton = new PathTool.DropdownButton("Water");
    private final JToggleButton raiseLowerButton = new JToggleButton("Raise/Lower");
    private final JToggleButton flattenButton = new JToggleButton("Flatten");
    private final PathTool.DropdownButton fluidButton = new PathTool.DropdownButton(fluidText());
    private final JToggleButton levelButton = new JToggleButton("Level");
    private final JToggleButton towardButton = new JToggleButton("Raise/Lower to target");
    private final JSpinner targetSpinner = OverlayStyle.spinner(new JSpinner(new SpinnerNumberModel(62, -64, 319, 1)));
    private final JToggleButton autoButton = new JToggleButton("Auto");
    private final JPanel targetPanel = new OverlayStyle.SurfacePanel(new GridBagLayout());
    private final WaterOverlay overlay = new WaterOverlay();
    private final JPanel optionsPanel = new StandardOptionsPanel(NAME, """
            <ul><li>Left-click to raise the water (Flatten: pull it to the target)
            <li>Right-click to lower the water
            <li>Ctrl+left-click to pick the Flatten target
            <li>Tab switches Raise/Lower and Flatten
            <li>Mode, fluid and target are on the map</ul>""");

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
        raiseLowerButton.setName("WaterBrush.RaiseLower");
        raiseLowerButton.setToolTipText(
                "Raise or lower the water from the surface under the cursor: the water stays level with it (Tab)");
        raiseLowerButton.addActionListener(event -> setMode(Mode.RAISE_LOWER));
        flattenButton.setName("WaterBrush.Flatten");
        flattenButton.setToolTipText("Pull the water surface to a target height: a level surface (Tab)");
        flattenButton.addActionListener(event -> setMode(Mode.FLATTEN));
        fluidButton.setName("WaterBrush.FluidMenu");
        fluidButton.setToolTipText("What the brushed water becomes: keep its type, water or lava");
        fluidButton.addActionListener(event -> {
            if (fluidButton.isShowing())
                OverlayStyle.popup(fluidMenu()).show(fluidButton, 0, fluidButton.getHeight());
        });
        levelButton.setName("WaterBrush.Level");
        levelButton.setToolTipText("Left click pulls the water surface up or down to the target; right click does nothing");
        levelButton.addActionListener(event -> setFlattenStyle(FlattenStyle.LEVEL));
        towardButton.setName("WaterBrush.TowardTarget");
        towardButton.setToolTipText("Left click only raises the water to the target, right click only lowers it");
        towardButton.addActionListener(event -> setFlattenStyle(FlattenStyle.TOWARD_TARGET));
        targetSpinner.setName("WaterBrush.Target");
        targetSpinner.setToolTipText("The height Flatten pulls the water surface to (Ctrl+left click picks it)");
        ((JSpinner.DefaultEditor) targetSpinner.getEditor()).getTextField().setColumns(4);
        targetSpinner.addChangeListener(event -> {
            target = (Integer) targetSpinner.getValue();
            overlay.repaint();
        });
        autoButton.setName("WaterBrush.AutoTarget");
        autoButton.setToolTipText(
                "Each stroke takes the water surface (on dry land the terrain) where it starts as its target");
        autoButton.addActionListener(event -> overlay.repaint());
        for (AbstractButton button : List.of(waterButton, raiseLowerButton, flattenButton, fluidButton, levelButton,
                towardButton, autoButton)) {
            OverlayStyle.button(button);
            button.setFocusable(false);
        }
        // label and field centred in a strip as high as the toolbar buttons
        var targetLabel = OverlayStyle.label(new JLabel("Target Y"), true);
        targetPanel.setName("WaterBrush.TargetPanel");
        var cell = new GridBagConstraints();
        cell.insets = new Insets(0, 10, 0, 6);
        targetPanel.add(targetLabel, cell);
        cell.insets = new Insets(0, 0, 0, 4);
        targetPanel.add(targetSpinner, cell);
        int fieldHeight = raiseLowerButton.getPreferredSize().height - 4;
        targetSpinner.setPreferredSize(new java.awt.Dimension(targetSpinner.getPreferredSize().width, fieldHeight));
        syncButtons();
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
        if (first) {
            stroke = null;
            if (isCtrlDown() && !inverse) {
                pickTarget(dimension, centreX, centreY);
                return; // the rest of this press paints nothing
            }
            if (mode == Mode.FLATTEN && autoButton.isSelected())
                setTarget(WaterStroke.surfaceOrTerrain(dimension, centreX, centreY));
            stroke = new WaterStroke(dimension, fluid);
        }
        if (stroke == null || (mode == Mode.FLATTEN && flattenStyle == FlattenStyle.LEVEL && inverse))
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
                var direction = flattenStyle == FlattenStyle.LEVEL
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
     * Ctrl+left click: the terrain height on dry land becomes the target; on water
     * a menu at the click offers the terrain height or the water surface.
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
            menu.add(item("Terrain Y " + terrain, "WaterBrush.PickTerrain", true, null,
                    () -> pick(terrain, "terrain")));
            menu.add(item("Water surface Y " + surface, "WaterBrush.PickSurface", true, null,
                    () -> pick(surface, "water surface")));
            if (view.isShowing())
                OverlayStyle.popup(menu).show(view, at.x, at.y);
        });
    }

    private void pick(int height, String what) {
        setTarget(height);
        overlay.showTransientInfoText("Flatten target: " + what + " Y " + height, INFO_MS);
    }

    // ---- settings ----

    void setMode(Mode mode) {
        this.mode = mode;
        if (typingField == targetSpinner)
            typing = null;
        syncButtons();
        overlay.refresh();
        overlay.showTransientInfoText(mode == Mode.FLATTEN ? "Flatten" : "Raise/Lower", INFO_MS);
    }

    Mode mode() {
        return mode;
    }

    void setFlattenStyle(FlattenStyle style) {
        flattenStyle = style;
        syncButtons();
        overlay.repaint();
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

    /** Sets the target (clamped to the dimension's heights) and shows it in the field. */
    void setTarget(int height) {
        var model = (SpinnerNumberModel) targetSpinner.getModel();
        int value = Math.clamp(height, (Integer) model.getMinimum(), (Integer) model.getMaximum());
        target = value;
        if (!Objects.equals(targetSpinner.getValue(), value))
            targetSpinner.setValue(value);
        overlay.repaint();
    }

    int target() {
        return target != null ? target : DefaultWaterLevel.FALLBACK;
    }

    private void syncButtons() {
        raiseLowerButton.setSelected(mode == Mode.RAISE_LOWER);
        flattenButton.setSelected(mode == Mode.FLATTEN);
        levelButton.setSelected(flattenStyle == FlattenStyle.LEVEL);
        towardButton.setSelected(flattenStyle == FlattenStyle.TOWARD_TARGET);
    }

    private String fluidText() {
        return "Fluid: " + switch (fluid) {
            case KEEP -> "Keep";
            case WATER -> "Water";
            case LAVA -> "Lava";
        };
    }

    /**
     * The target belongs to the heights of the dimension in the view: the first
     * dimension sets it to its default water level.
     */
    private void syncDimension() {
        Dimension dimension = getView() == null ? null : getDimension();
        if (dimension == null)
            return;
        var model = (SpinnerNumberModel) targetSpinner.getModel();
        model.setMinimum(dimension.getMinHeight());
        model.setMaximum(dimension.getMaxHeight() - 1);
        setTarget(target != null ? target : DefaultWaterLevel.of(dimension));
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
        var controls = new JPanel(new GridBagLayout());
        var cell = new GridBagConstraints();
        cell.anchor = GridBagConstraints.WEST;
        cell.insets = new Insets(2, 0, 2, 8);
        controls.add(new JLabel("Default water level"), cell);
        cell.gridx = 1;
        controls.add(level, cell);
        cell.gridx = 0;
        cell.gridy = 1;
        cell.gridwidth = 2;
        controls.add(move, cell);
        var note = OverlayStyle.label(new JLabel("<html><div style='width:240px'>Ctrl+Z takes back moved water, "
                + "not the default water level. Lava at the old level moves too.</div></html>"), true);
        note.setFont(OverlayStyle.font(Font.PLAIN, 13f));
        operationPanel = OperationPanel.create("WaterBrush", "Set default water level",
                "The level WorldPainter gives new tiles, restores with the Sponge and builds beaches against. "
                        + "Existing water stays where it is unless you move it along.",
                controls, note, this::closeOperation,
                () -> applyDefaultWaterLevel((Integer) level.getValue(), move.isSelected()));
        applyOperation = () -> applyDefaultWaterLevel((Integer) level.getValue(), move.isSelected());
        overlay.showOperationPanel(operationPanel);
    }

    void applyDefaultWaterLevel(int level, boolean moveWater) {
        Dimension dimension = getDimension();
        int old = DefaultWaterLevel.of(dimension);
        DefaultWaterLevel.set(dimension, level, moveWater);
        // a target that still was the default follows it
        if (target() == old)
            setTarget(level);
        closeOperation();
        overlay.showTransientInfoText("Default water level: Y " + level, INFO_MS);
    }

    void closeOperation() {
        if (operationPanel == null)
            return;
        if (typingField == defaultLevelField)
            typing = null;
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
     * panel's default water level or, in Flatten, the target (Enter confirms,
     * Escape restores); Enter / Escape apply / cancel the open panel; Tab switches
     * Raise/Lower and Flatten.
     */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (!isActive() || overlayView == null)
            return false;
        Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        if (focus != null && focus.isShowing() && !PathTool.allowsMapShortcut(overlayView, focus))
            return false;
        if (typing != null) {
            if (event.getID() == KeyEvent.KEY_TYPED)
                return true; // typed characters belong to the number
            return event.getID() != KeyEvent.KEY_PRESSED || handleTyping(event);
        }
        if (event.getID() != KeyEvent.KEY_PRESSED)
            return event.getID() == KeyEvent.KEY_TYPED && event.getKeyChar() == '\t' && cursorWorld != null;
        int code = event.getKeyCode();
        if (operationPanel != null && (code == KeyEvent.VK_ENTER || code == KeyEvent.VK_ESCAPE)) {
            if (code == KeyEvent.VK_ENTER)
                applyOperation.run();
            else
                closeOperation();
            return true;
        }
        if (cursorWorld == null || event.isControlDown() || event.isAltDown() || event.isMetaDown())
            return false;
        if (NumericInput.startsTyping(code, event.getKeyChar())) {
            JSpinner field = operationPanel != null ? defaultLevelField : mode == Mode.FLATTEN ? targetSpinner : null;
            if (field == null)
                return false;
            typing = new NumericInput();
            typingField = field;
            typingRevert = (Integer) field.getValue();
            return handleTyping(event);
        }
        if (code == KeyEvent.VK_TAB && !event.isShiftDown()) {
            setMode(mode == Mode.RAISE_LOWER ? Mode.FLATTEN : Mode.RAISE_LOWER);
            return true;
        }
        return false;
    }

    /** One key while typing a number; other keys do nothing until Enter or Escape. */
    private boolean handleTyping(KeyEvent event) {
        int code = event.getKeyCode();
        if (code == KeyEvent.VK_ENTER || code == KeyEvent.VK_ESCAPE) {
            if (code == KeyEvent.VK_ESCAPE)
                typingField.setValue(typingRevert);
            boolean panelField = typingField == defaultLevelField;
            typing = null;
            typingField = null;
            // Enter on the panel's number applies the panel, as in the Path Tool
            if (code == KeyEvent.VK_ENTER && panelField)
                applyOperation.run();
            overlay.repaint();
            return true;
        }
        if (typing.handleKey(code, event.getKeyChar(), event.isControlDown())) {
            var model = (SpinnerNumberModel) typingField.getModel();
            long typed = Math.round(typing.edited() ? typing.apply(typingRevert) : typingRevert);
            typingField.setValue((int) Math.clamp(typed, (Integer) model.getMinimum(), (Integer) model.getMaximum()));
            // a typed target is meant for the following strokes
            if (typingField == targetSpinner)
                autoButton.setSelected(false);
            overlay.repaint();
        }
        return true;
    }

    // ---- HUD texts ----

    /**
     * What the mouse is over: depth, water surface and terrain height, or null off
     * the map.
     */
    static String readout(Dimension dimension, int x, int y) {
        if (dimension.getTile(x >> TILE_SIZE_BITS, y >> TILE_SIZE_BITS) == null)
            return null;
        int terrain = dimension.getIntHeightAt(x, y), level = dimension.getWaterLevelAt(x, y);
        if (level <= terrain)
            return "Dry · Depth 0 · Surface – · Terrain Y " + terrain;
        String fluid = dimension.getBitLayerValueAt(FloodWithLava.INSTANCE, x, y) ? "Lava" : "Water";
        return fluid + " · Depth " + (level - terrain) + " · Surface Y " + level + " · Terrain Y " + terrain;
    }

    /** How to use the current mode, or the number being typed: the header at the top centre. */
    String header() {
        if (typing != null)
            return (typingField == targetSpinner ? "Flatten target Y: " : "Default water level: ")
                    + typing.display(Integer.toString(typingRevert)) + "   (Enter / Esc)";
        if (mode == Mode.RAISE_LOWER)
            return "Left: raise water · Right: lower water";
        String to = autoButton.isSelected() ? "the surface where the stroke starts" : "Y " + target();
        return flattenStyle == FlattenStyle.LEVEL
                ? "Left: flatten water to " + to + " · Ctrl+left: pick target"
                : "Left: raise to " + to + " · Right: lower to " + to + " · Ctrl+left: pick target";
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

    private static BufferedImage loadOverlayIcon() {
        var url = Objects.requireNonNull(WaterBrush.class.getResource("/icons/droplets.svg"),
                "Water Brush overlay SVG not found");
        SVGDocument document = Objects.requireNonNull(new SVGLoader().load(url),
                "Water Brush overlay SVG could not be loaded");
        var icon = new BufferedImage(OVERLAY_ICON_SIZE, OVERLAY_ICON_SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = icon.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            var viewBox = document.viewBox();
            graphics.scale(OVERLAY_ICON_SIZE / viewBox.getWidth(), OVERLAY_ICON_SIZE / viewBox.getHeight());
            document.render(null, graphics);
        } finally {
            graphics.dispose();
        }
        return icon;
    }

    // ---- the floating HUD ----

    private class WaterOverlay extends MapToolOverlay
    {
        private static final int GAP = 8;

        /** Left edge of the toolbar and of the brush info below it. */
        private int toolbarLeft;
        /** Right edge of the brush info (painted, measured when painted). */
        private int brushInfoRight;

        WaterOverlay() {
            super(loadOverlayIcon());
            for (JComponent control : List.of(waterButton, raiseLowerButton, flattenButton, fluidButton, levelButton,
                    towardButton, targetPanel, autoButton))
                add(control);
        }

        /** Buttons follow the mode: the Flatten controls only show in Flatten. */
        void refresh() {
            boolean flatten = mode == Mode.FLATTEN;
            levelButton.setVisible(flatten);
            towardButton.setVisible(flatten);
            targetPanel.setVisible(flatten);
            autoButton.setVisible(flatten);
            layoutToolbar();
        }

        private void layoutToolbar() {
            int height = waterButton.getPreferredSize().height;
            // two characters in from the left: WorldPainter draws an icon in the view's
            // top left corner
            toolbarLeft = GAP + 2 * waterButton.getFontMetrics(waterButton.getFont()).charWidth('M');
            int x = place(waterButton, toolbarLeft, height) + GAP;
            x = place(raiseLowerButton, x, height);
            x = place(flattenButton, x, height) + GAP;
            x = place(fluidButton, x, height) + GAP;
            if (mode == Mode.FLATTEN) {
                x = place(levelButton, x, height);
                x = place(towardButton, x, height) + GAP;
                x = place(targetPanel, x, height);
                place(autoButton, x, height);
            }
            for (PathTool.DropdownButton dropdown : List.of(waterButton, fluidButton))
                dropdown.validate();
            targetPanel.validate();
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
            for (Component control : List.of(waterButton, raiseLowerButton, flattenButton, fluidButton, levelButton,
                    towardButton, targetPanel, autoButton))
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
                paintHeader(g, header());
                paintReadout(g);
            } finally {
                g.dispose();
            }
        }

        /** Radius and intensity of WorldPainter's brush, below the toolbar (display only). */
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

        /** Depth, surface and terrain under the mouse (the brush centre while painting). */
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

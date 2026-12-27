package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.geom.Point2D;
import java.awt.geom.NoninvertibleTransformException;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;
import java.awt.event.AWTEventListener;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowEvent;
import java.beans.PropertyVetoException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.Set;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import jpen.PButton;
import jpen.PButtonEvent;
import org.ironsight.wpplugin.macromachine.Gui.ItemPicker.GridPicker;
import org.ironsight.wpplugin.macromachine.Gui.MapToolOverlay;
import org.ironsight.wpplugin.macromachine.Gui.OperationPanel;
import org.ironsight.wpplugin.macromachine.Gui.OverlayStyle;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.LucideIcons;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.NumericInput;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.PathTool;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.TransformBoxEditor;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.PathTransformBox;
import org.pepsoft.util.AwtUtils;
import org.pepsoft.worldpainter.Dimension;
import org.pepsoft.worldpainter.WorldPainterView;
import org.pepsoft.worldpainter.brushes.Brush;
import org.pepsoft.worldpainter.operations.AbstractBrushOperation;

/**
 * A map tool that paints with WorldPainter's brush, radius, intensity and
 * filter, in one of several modes. This class is everything around the
 * painting: the HUD on the map (Tool and Mode menus, the flatten target with
 * Auto, the brush card, the explanation and the readout at the cursor), the
 * brush picker, typing numbers over the map, the keys and the operation panel.
 *
 * @param <M>
 *            the tool's modes; their order is Tab's cycle
 */
public abstract class BrushTool<M extends Enum<M> & BrushMode> extends AbstractBrushOperation
        implements
            KeyEventDispatcher
{
    /** The flatten target before the tool has met a dimension. */
    private static final float FALLBACK_TARGET = 62;
    private static final int INFO_MS = 2400;
    /**
     * Pixels around a handle that grab it, and the smallest half of a placed
     * brush's box.
     */
    private static final int HANDLE_REACH = 12, SMALLEST_BOX = 24;
    /** From the node to the gauge of its strength, in pixels. */
    private static final double GAUGE_OFFSET = 40;
    /** The gauge's greatest length, and where the anchor hangs below its node. */
    private static final int GAUGE_LENGTH = 240, ANCHOR_OFFSET = 34;
    /**
     * Target bounds while no dimension is in the view (a 1.18+ Java world's
     * heights).
     */
    private static final int DEFAULT_MIN_TARGET = -64, DEFAULT_MAX_TARGET = 319;

    private M mode;
    /** Whether heights are whole blocks (water) or have fractions (terrain). */
    private final boolean wholeBlocks;
    /**
     * Flatten's target height; null until the tool first meets a dimension. Kept
     * until WorldPainter closes.
     */
    private Float target;
    private final TypedNumber targetNumber;

    private WorldPainterView overlayView;
    /** The map block under the mouse, or null when the mouse is not on the map. */
    private Point cursorWorld;
    /** The brush the HUD and the placed brush were last updated for. */
    private Brush shownBrush;
    /** The open operation panel, its number and its Apply. */
    private JPanel operationPanel;
    private TypedNumber panelNumber;
    private Runnable applyOperation;
    /**
     * A number being typed over the map, what it sets (the mode's value or the open
     * panel's number) and the value before.
     */
    private NumericInput typing;
    private TypedNumber typedNumber;
    private double typingRevert;
    /** Auto before typing the target: Escape restores it with the target. */
    private boolean typingAuto;

    private final PathTool.DropdownButton settingsButton = new PathTool.DropdownButton("Tool");
    private final PathTool.DropdownButton modeButton;
    /** The tool's own dropdowns, between the mode and its value. */
    private final List<PathTool.DropdownButton> dropdowns = new ArrayList<>();
    /**
     * Shows the mode's value; a click, or typing a number over the map, edits it,
     * as in the other map tools.
     */
    private final JButton valueButton = new JButton();
    private final JToggleButton autoButton = new JToggleButton("Auto");
    /** Shows the brush's lines at the mouse. */
    private final JToggleButton contourButton = new JToggleButton("Contour",
            LucideIcons.icon("eye", 16, OverlayStyle.TEXT), true);
    /** How a placed brush ({@link #placed}) changes the terrain. */
    private final JButton mergeButton = new JButton();
    /** For a placed brush: shown while there is one. */
    private final JButton removeButton = new JButton("Cancel"), applyButton = new JButton("Apply");
    /** The handle of the placed brush under the mouse, or null. */
    private TransformBoxEditor.Hit hoveredHandle;
    private boolean hoveredGauge, hoveredNode;
    /** {@link #beforeCommand} hid what the placed brush shows. */
    private boolean interrupted;
    private final AWTEventListener commands = this::onEventAnywhere;
    /** Where the brush is placed; a closed world is not kept for it. */
    private WeakReference<Dimension> placedOn = new WeakReference<>(null);
    /** The tool that is on the map, or null. */
    private static volatile BrushTool<?> active;
    /** How many {@link #withoutPlaced} tasks are running. */
    private static final AtomicInteger OTHERS_AT_WORK = new AtomicInteger();
    /** The placed brush's editor, as the Path Tool's. */
    private final PathTool.DropdownButton editorButton = new PathTool.DropdownButton("");
    private BrushLibrary library = new WorldPainterBrushes();
    private final BrushPicker picker;
    private final BrushCard card;
    private final HudOverlay overlay;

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

        @Override
        public void mousePressed(MouseEvent event) {
            if (overlayView != null && placed() != null && SwingUtilities.isLeftMouseButton(event) && !event.isAltDown()
                    && !event.isMetaDown())
                pressPlaced(event.getPoint());
        }

        @Override
        public void mouseReleased(MouseEvent event) {
            PlacedBrush placed = placed();
            if (overlayView == null || placed == null || !placed.dragging() || !SwingUtilities.isLeftMouseButton(event))
                return;
            track(event);
            switch (placed.finishDrag()) {
                case NEXT_EDITOR -> selectEditor(placed.editor());
                case ANCHOR_RESET -> {
                    showMessage("Anchor back at the node");
                    placedChanged(true);
                }
                case OTHER -> placedChanged(true);
            }
            overlay.refresh();
        }

        private void track(MouseEvent event) {
            if (overlayView == null)
                return;
            Point mouse = MapToolOverlay.mouseInView(event);
            cursorWorld = overlayView.viewToWorld(mouse);
            PlacedBrush placed = placed();
            if (placed != null && placed.dragging()) {
                Point2D.Double cursor = placed.cursor(mouse, event.isShiftDown());
                if (placed.gauging())
                    modeNumber().set(placed.gauged(cursor));
                else
                    placed.drag(toWorld(cursor));
                placedChanged(false);
            } else {
                hoverPlaced(mouse);
                if (interrupted && MenuSelectionManager.defaultManager().getSelectedPath().length == 0) {
                    placedChanged(true);
                    overlay.refresh(); // it may be another dimension now
                }
            }
            overlay.repaint();
        }
    };
    private final ComponentAdapter resizeListener = new ComponentAdapter() {
        @Override
        public void componentResized(ComponentEvent event) {
            resizeOverlay();
        }
    };

    /**
     * @param wholeBlocks
     *            whether the flatten target is a whole block
     * @param overlayIcon
     *            resource path of the SVG next to the tool's name on the map
     */
    protected BrushTool(String name, String description, String statisticsKey, M firstMode, boolean wholeBlocks,
            String overlayIcon) {
        super(name, description, 100, statisticsKey);
        this.mode = firstMode;
        this.wholeBlocks = wholeBlocks;
        targetNumber = new TypedNumber("target", "Flatten target", "Y ", wholeBlocks, this::target,
                height -> setTarget((float) height));
        modeButton = new PathTool.DropdownButton(modeText());
        overlay = new HudOverlay(overlayIcon);
        picker = new BrushPicker(componentName("BrushPicker"), this::getBrush, this::closePicker);
        picker.setVisible(false);
        picker.brightToggle().getModel().addItemListener(event -> overlay.repaint()); // the card follows it
        card = new BrushCard(this, picker, this::openPicker);
        card.setName(componentName("BrushCard"));
        overlay.add(card);
        overlay.add(picker);

        settingsButton.setName(componentName("ToolSettings"));
        settingsButton.setToolTipText("The tool's settings, trim brushes, help");
        opens(settingsButton, this::settingsMenu);
        modeButton.setName(componentName("ModeMenu"));
        modeButton.setToolTipText("What the brush does (Tab cycles the modes)");
        opens(modeButton, this::modeMenu);
        autoButton.setName(componentName("AutoTarget"));
        autoButton.setSelected(true); // on at first: a Flatten stroke levels to where it starts
        autoButton.addActionListener(event -> overlay.repaint());
        valueButton.setName(componentName("Target"));
        valueButton.addActionListener(event -> typeValue());
        contourButton.setName(componentName("Contour"));
        contourButton.setToolTipText("The brush's contour lines at the mouse, where it will paint (C)");
        contourButton.addActionListener(event -> setContour(contourButton.isSelected()));
        for (AbstractButton button : List.of(settingsButton, modeButton, contourButton, valueButton, autoButton))
            addToHud(button);
        enlarge(modeButton);
        mergeButton.setName(componentName("Merge"));
        mergeButton.setToolTipText("<html>Click to switch how it changes the terrain:<br>"
                + "Raise from bottom: it rises from the ground at its anchor, lower hills disappear in it, as in Mountain.<br>"
                + "Add to terrain: its height is added to the terrain, hills stay on it, as in Raise/Lower.</html>");
        mergeButton.addActionListener(event -> {
            setAddsToTerrain(!addsToTerrain());
            overlay.refresh();
        });
        removeButton.setName(componentName("RemovePlaced"));
        removeButton.setToolTipText("Remove it: the terrain is as before (Esc)");
        removeButton.addActionListener(event -> removePlaced());
        applyButton.setName(componentName("ApplyPlaced"));
        applyButton.setToolTipText("Keep it, as one undo step (Enter)");
        applyButton.addActionListener(event -> applyPlacedNow());
        editorButton.setName(componentName("Editor"));
        editorButton.setToolTipText("What the node's handles change (also: click the node for the next one)");
        opens(editorButton, this::editorMenu);
        for (JButton button : List.of(mergeButton, editorButton, removeButton, applyButton))
            addToHud(button);
        OverlayStyle.primaryButton(applyButton);
        contourButton.setSelectedIcon(LucideIcons.icon("eye", 16, OverlayStyle.ON_ACCENT));
        showValue();
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(this);
    }

    // ---- what a tool adds ----

    /** The tool's own entries at the top of the Tool menu. */
    protected abstract void addSettings(JPopupMenu menu);

    protected abstract void showHelp();

    /** How to paint in the current mode, one line per action. */
    protected abstract List<String> modeExplanation();

    /** What is at a position on the map, next to the mouse. */
    protected abstract String readout(Dimension dimension, int x, int y);

    /** The flatten target when the tool first meets a dimension. */
    protected abstract float initialTarget(Dimension dimension);

    /** A stroke is running: the brush's lines dim, so the terrain shows. */
    protected abstract boolean painting();

    /**
     * The node of a mode that places the brush instead of painting with it, or
     * null.
     */
    protected PlacedBrush placed() {
        return null;
    }

    /** Changes the map as the placed brush shows; false if it cannot. */
    protected boolean applyPlaced() {
        return false;
    }

    /**
     * Shows the placed brush on the terrain as it is now, until it is applied.
     *
     * @param settled
     *            false while the user is still dragging
     */
    protected void showPlaced(boolean settled) {
    }

    /** Takes {@link #showPlaced} back: the terrain is as before. */
    protected void hidePlaced() {
    }

    /** The terrain height at a position, without what {@link #showPlaced} shows. */
    protected float groundAt(Dimension dimension, int x, int y) {
        return dimension.getHeightAt(x, y);
    }

    /** The image files of brushes changed. */
    protected void brushImagesReloaded() {
    }

    /** How high the brush's contour lines are, in blocks: one every 10. */
    protected int contourHeight() {
        return BrushPicker.peak();
    }

    /** Ctrl + left click picks the current mode's number from the map. */
    protected boolean picksNumber() {
        return true;
    }

    /** The number the current mode works with, or null if it has none. */
    protected TypedNumber modeNumber() {
        return mode.flattens() ? targetNumber : null;
    }

    /** The value button's text and tooltip for {@link #modeNumber}. */
    protected String valueText() {
        return "Target: " + targetText();
    }

    protected String valueTooltip() {
        return "The height Flatten pulls to: click or type a number over the map, or Ctrl + left click the map to pick it";
    }

    /** Adds a dropdown to the toolbar, right of the mode. */
    protected final void addDropdown(PathTool.DropdownButton button, Supplier<JPopupMenu> menu) {
        opens(button, menu);
        dropdowns.add(button);
        addToHud(button);
    }

    protected final void setAutoTooltip(String tooltip) {
        autoButton.setToolTipText(tooltip);
    }

    private void addToHud(AbstractButton button) {
        OverlayStyle.button(button);
        button.setFocusable(false);
        overlay.add(button);
    }

    /** Half as large again as the others: the mode is what the brush does. */
    private static void enlarge(AbstractButton button) {
        Font font = button.getFont().deriveFont(button.getFont().getSize2D() * 1.5f);
        button.setFont(font);
        for (Component label : button.getComponents())
            label.setFont(font);
        button.setBorder(new EmptyBorder(8, 18, 8, 18));
    }

    private static void opens(PathTool.DropdownButton button, Supplier<JPopupMenu> menu) {
        button.addActionListener(event -> {
            if (button.isShowing())
                OverlayStyle.popup(menu.get()).show(button, 0, button.getHeight());
        });
    }

    /** Names of Swing components start with the tool: "WaterBrush.ModeMenu". */
    protected final String componentName(String part) {
        return getName().replace(" ", "") + "." + part;
    }

    /** Whether the brush's contour lines follow the mouse. */
    public final void setContour(boolean shown) {
        contourButton.setSelected(shown);
        overlay.repaint();
    }

    public final boolean contour() {
        return contourButton.isSelected();
    }

    /**
     * How many blocks Raise/Lower moves per tick at the brush's centre: 8 at full
     * intensity, twice as fast as WorldPainter's Height tool.
     */
    protected final float raisedPerTick(float dynamicLevel) {
        float intensity = dynamicLevel * getLevel();
        return 8 * intensity * intensity;
    }

    // ---- a placed brush ----

    /** The brush's own rotation, counter-clockwise. */
    private double ownDegrees() {
        return getBrush() == null ? 0 : -BrushPicture.degrees(getBrush());
    }

    /** The brush without its own rotation. */
    protected final Brush uprightBrush() {
        return BrushPicture.unrotated(getBrush());
    }

    /** Whether a brush is placed in the dimension on the map. */
    protected final boolean hasPlaced() {
        PlacedBrush placed = placed();
        return placed != null && placed.isPlaced() && getBrush() != null && placedOn.get() == viewDimension();
    }

    /** The placed brush, or what it shows, changed or went away. */
    protected final void placedChanged(boolean settled) {
        interrupted = OTHERS_AT_WORK.get() > 0;
        if (interrupted)
            return; // the mouse shows it later
        if (hasPlaced() && overlayView != null)
            showPlaced(settled);
        else
            hidePlaced();
    }

    /** Left button: places the brush, or grabs the placed one or a handle of it. */
    private void pressPlaced(Point view) {
        if (getBrush() == null || viewDimension() == null)
            return;
        keepTypedValue();
        PlacedBrush placed = placed();
        var world = toWorld(new Point2D.Double(view.x, view.y));
        var move = new TransformBoxEditor.Hit(TransformBoxEditor.Handle.MOVE, 0);
        if (!hasPlaced()) {
            placedOn = new WeakReference<>(viewDimension());
            placed.place((int) Math.floor(world.x), (int) Math.floor(world.y), getRadius(), ownDegrees());
            placed.startDrag(move, view, world);
            placedChanged(true);
            overlay.refresh();
            return;
        }
        hoverPlaced(view);
        if (hoveredGauge)
            placed.startGauge(view, modeNumber().value(), gaugeScale());
        else if (hoveredHandle != null && hoveredHandle.handle() == TransformBoxEditor.Handle.PIVOT)
            placed.startAnchor(view, world, anchorBlock());
        else if (hoveredHandle != null)
            placed.startDrag(hoveredHandle, view, world);
        else if (hoveredNode)
            placed.startOnNode(view, world);
        else if (isInside(placed, world))
            placed.startDrag(move, view, world);
        else
            showMessage("Apply or cancel it before placing another");
        overlay.repaint();
    }

    /** Finds what of the placed brush is under the mouse. */
    private void hoverPlaced(Point view) {
        hoveredHandle = null;
        hoveredGauge = hoveredNode = false;
        if (!hasPlaced())
            return;
        Point2D anchor = !addsToTerrain() ? anchorInView() : null;
        if (placed().editor() == PlacedBrush.Editor.TRANSFORM)
            hoveredHandle = placed().handleAt(view, placedBox(), anchor, HANDLE_REACH);
        else {
            hoveredGauge = groundAtFoot() != null && gaugeHandle().distance(view) <= HANDLE_REACH;
            if (!hoveredGauge && anchor != null && anchor.distance(view) <= HANDLE_REACH)
                hoveredHandle = new TransformBoxEditor.Hit(TransformBoxEditor.Handle.PIVOT, 0);
        }
        hoveredNode = !hoveredGauge && nodeInView().distance(view) <= HANDLE_REACH;
        if (hoveredNode && hoveredHandle != null) // the anchor was put near the node: the nearer one
            if (hoveredHandle.handle() == TransformBoxEditor.Handle.PIVOT
                    && nodeInView().distance(view) <= anchor.distance(view))
                hoveredHandle = null;
            else
                hoveredNode = false;
    }

    private JPopupMenu editorMenu() {
        var menu = new JPopupMenu();
        var group = new ButtonGroup();
        for (PlacedBrush.Editor choice : PlacedBrush.Editor.values()) {
            var item = new JRadioButtonMenuItem(choice.title, LucideIcons.icon(choice.icon, 16, OverlayStyle.TEXT),
                    choice == placed().editor());
            item.setName(componentName("Editor." + choice.name()));
            item.addActionListener(event -> selectEditor(choice));
            group.add(item);
            menu.add(item);
        }
        return menu;
    }

    private void selectEditor(PlacedBrush.Editor editor) {
        placed().select(editor);
        hoveredHandle = null;
        hoveredGauge = false;
        showMessage(editor.title);
        overlay.refresh();
    }

    private Point2D.Double nodeInView() {
        return toView(placed().shown().centre());
    }

    /**
     * Whether the placed brush's height is added to the terrain; otherwise it rises
     * from the ground at one position, which its anchor selects.
     */
    protected boolean addsToTerrain() {
        return false;
    }

    protected void setAddsToTerrain(boolean adds) {
    }

    /**
     * The anchor's handle: on its block, or hanging below the node while it is
     * there.
     */
    private Point2D.Double anchorInView() {
        Point anchor = placed().anchor();
        if (anchor != null)
            return toView(new Point2D.Double(anchor.x + 0.5, anchor.y + 0.5));
        Point2D.Double node = nodeInView();
        return new Point2D.Double(node.x, node.y + ANCHOR_OFFSET);
    }

    private Point anchorBlock() {
        Point2D.Double at = toWorld(anchorInView());
        return new Point((int) Math.floor(at.x), (int) Math.floor(at.y));
    }

    /** The terrain height the placed brush rises from; null off the map. */
    private Float groundAtFoot() {
        Dimension dimension = viewDimension();
        Point2D.Double centre = placed().shown().centre();
        Point foot = !addsToTerrain()
                ? placed().foot()
                : new Point((int) Math.floor(centre.x), (int) Math.floor(centre.y));
        return dimension == null || !Positions.onMap(dimension, foot.x, foot.y)
                ? null
                : groundAt(dimension, foot.x, foot.y);
    }

    /**
     * As the Path Tool's height gauge, but a very strong one still fits the view.
     */
    private double gaugeScale() {
        return placed().gauging()
                ? placed().gaugeScale()
                : Math.min(3, GAUGE_LENGTH / Math.max(Math.abs(modeNumber().value()), 1));
    }

    private Point2D.Double gaugeHandle() {
        Point2D.Double node = nodeInView();
        return new Point2D.Double(node.x + GAUGE_OFFSET, node.y - modeNumber().value() * gaugeScale());
    }

    private boolean isInside(PlacedBrush placed, Point2D world) {
        try {
            Point2D at = placed.toWorld().inverseTransform(world, null);
            return Math.abs(at.getX()) <= 1 && Math.abs(at.getY()) <= 1;
        } catch (NoninvertibleTransformException exception) {
            return false; // scaled to nothing
        }
    }

    /** The placed brush's square, at least large enough for its handles. */
    private TransformBoxEditor.ShownBox placedBox() {
        PlacedBrush.Node node = placed().shown();
        AffineTransform frame = PathTransformBox.frame(node.degrees());
        Point2D centre = PathTransformBox.frame(-node.degrees()).transform(toView(node.centre()), null);
        double reach = (node.radius() + 0.5) * pixelsPerBlock();
        double halfX = Math.max(Math.abs(node.scaleX()) * reach, SMALLEST_BOX);
        double halfY = Math.max(Math.abs(node.scaleY()) * reach, SMALLEST_BOX);
        return new TransformBoxEditor.ShownBox(frame,
                new Rectangle2D.Double(centre.getX() - halfX, centre.getY() - halfY, 2 * halfX, 2 * halfY));
    }

    private double pixelsPerBlock() {
        return overlayView.worldToView(0, 0, 1024, 1024).width / 1024.0;
    }

    private Point2D.Double toView(Point2D world) {
        Point origin = overlayView.worldToView(0, 0);
        double block = pixelsPerBlock();
        return new Point2D.Double(origin.x + world.getX() * block, origin.y + world.getY() * block);
    }

    private Point2D.Double toWorld(Point2D view) {
        Point origin = overlayView.worldToView(0, 0);
        double block = pixelsPerBlock();
        return new Point2D.Double((view.getX() - origin.x) / block, (view.getY() - origin.y) / block);
    }

    private void removePlaced() {
        placed().remove();
        hidePlaced();
        hoveredHandle = null;
        overlay.refresh();
    }

    private void applyPlacedNow() {
        if (OTHERS_AT_WORK.get() > 0) {
            showMessage("A macro is running: apply it afterwards");
            return;
        }
        keepTypedValue();
        placed().cancelDrag();
        if (applyPlaced()) {
            placed().remember(getRadius(), ownDegrees());
            removePlaced();
        }
    }

    /** The brush as it is shown: placed, or at a block below the mouse. */
    private PlacedBrush.Node shownNode(int blockX, int blockY) {
        if (hasPlaced())
            return placed().shown();
        return placed() != null
                ? placed().next(blockX, blockY, getRadius(), ownDegrees())
                : new PlacedBrush.Node(new Point2D.Double(blockX + 0.5, blockY + 0.5), getRadius(), 1, 1, ownDegrees());
    }

    /** Radius of the brush as it is shown. */
    private double shownRadius() {
        PlacedBrush.Node node = shownNode(0, 0);
        return (node.radius() + 0.5) * Math.max(Math.abs(node.scaleX()), Math.abs(node.scaleY())) - 0.5;
    }

    /**
     * Width and height of the brush as it is shown, along its own sides, as "1.000
     * × 640 m". A block is a metre.
     */
    public final String sizeText() {
        PlacedBrush.Node node = shownNode(0, 0);
        double size = 2 * node.radius() + 1;
        return String.format(Locale.GERMANY, "%,d × %,d m", Math.round(size * Math.abs(node.scaleX())),
                Math.round(size * Math.abs(node.scaleY())));
    }

    /**
     * How sharp the brush is as it is shown, as "Detail: 1.7 pixels per block": the
     * pixels of its image that make one block, where it is stretched most. Null
     * without an image, and while it is being read.
     */
    public final String detailText() {
        BrushPicture picture = getBrush() == null ? null : BrushPicture.of(getBrush(), BrushPicker.peak(), overlay);
        if (picture == null || picture.imageSize == 0)
            return null;
        double detail = picture.imageSize / (2 * shownRadius() + 1);
        return sizeWarning() == null
                ? String.format(Locale.ROOT, "Detail: %.1f pixels per block", detail)
                : String.format(Locale.ROOT, "Detail: %.2f pixels per block", Math.min(detail, 0.99)); // never
                                                                                                       // 1.00
    }

    // ---- the flatten target ----

    /**
     * Ctrl + left click in the Flatten modes: the terrain height on dry land
     * becomes the target; on water a menu at the click offers the terrain height or
     * the water surface.
     */
    protected final void pickTarget(Dimension dimension, int x, int y) {
        float terrain = wholeBlocks ? dimension.getIntHeightAt(x, y) : dimension.getHeightAt(x, y);
        if (!Positions.isWet(dimension, x, y)) {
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
            menu.add(item("Terrain: Y " + digits(terrain), componentName("PickTerrain"), true, null,
                    () -> pick(terrain, "terrain")));
            menu.add(item("Water surface: Y " + surface, componentName("PickSurface"), true, null,
                    () -> pick(surface, "water surface")));
            if (view.isShowing())
                OverlayStyle.popup(menu).show(view, at.x, at.y);
        });
    }

    /**
     * A picked target is meant for the following strokes, like a typed one: Auto
     * goes off.
     */
    public final void pick(float height, String what) {
        setTarget(height);
        setAutoTarget(false);
        showMessage("Flatten target: " + targetText() + " (" + what + ")");
    }

    public final void setAutoTarget(boolean auto) {
        autoButton.setSelected(auto);
        overlay.repaint();
    }

    public final boolean autoTarget() {
        return autoButton.isSelected();
    }

    /** Sets the target (clamped to the dimension's heights) and shows it. */
    public final void setTarget(float height) {
        target = Math.clamp(wholeBlocks ? Math.round(height) : height, (float) minHeight(), (float) maxHeight());
        valueChanged();
    }

    /** The target, within the heights of the dimension now in the view. */
    public final float target() {
        return target != null ? Math.clamp(target, (float) minHeight(), (float) maxHeight()) : FALLBACK_TARGET;
    }

    protected final String targetText() {
        return targetNumber.text(target());
    }

    /** At most two decimals, none for a whole number: "70", "70.3". */
    protected static String digits(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    // ---- settings ----

    public final void setMode(M mode) {
        super.interrupt(); // a running stroke or drag ends in the mode it began in
        if (placed() != null)
            placed().cancelDrag();
        this.mode = mode;
        if (typing != null && typedNumber != panelNumber)
            endTyping(); // the typed number belongs to the mode it was typed in
        modeButton.setContent(modeText(), null);
        placedChanged(true);
        showWorldPaintersOutline();
        valueChanged();
        showMessage(mode.title());
    }

    public final M mode() {
        return mode;
    }

    private M nextMode() {
        M[] modes = mode.getDeclaringClass().getEnumConstants();
        return modes[(mode.ordinal() + 1) % modes.length];
    }

    private String modeText() {
        return "Mode: " + mode.title();
    }

    /** Shows the mode's value again after it changed; its width may change. */
    protected final void valueChanged() {
        showValue();
        overlay.refresh();
    }

    /**
     * The mode's value in the toolbar; while it is typed, the header shows the
     * typed text.
     */
    private void showValue() {
        if (modeNumber() == null)
            return;
        valueButton.setText(valueText());
        valueButton.setToolTipText(valueTooltip());
    }

    /** The dimension in the view, or null without a view. */
    protected final Dimension viewDimension() {
        return getView() == null ? null : getDimension();
    }

    protected final int minHeight() {
        Dimension dimension = viewDimension();
        return dimension == null ? DEFAULT_MIN_TARGET : dimension.getMinHeight();
    }

    /** The highest block of the dimension in the view. */
    protected final int maxHeight() {
        Dimension dimension = viewDimension();
        return dimension == null ? DEFAULT_MAX_TARGET : dimension.getMaxHeight() - 1;
    }

    // ---- the brush ----

    /** The picker over the whole viewport, with WorldPainter's brushes. */
    public final void openPicker() {
        closeOperation();
        keepTypedValue();
        if (!picker.open(library)) {
            showMessage("WorldPainter's brushes are not available");
            return;
        }
        picker.setBounds(0, 0, overlay.getWidth(), overlay.getHeight());
        overlay.setComponentZOrder(picker, 0);
        picker.setVisible(true);
        overlay.repaint();
    }

    public final void closePicker() {
        if (!picker.isVisible())
            return;
        picker.remember();
        picker.setVisible(false);
        // the search field had the focus: back to the map, so its shortcuts work again
        if (overlayView != null)
            overlayView.requestFocusInWindow();
        overlay.repaint();
    }

    /** The open picker, or null (test and screenshot hook). */
    public final GridPicker picker() {
        return picker.isVisible() ? picker : null;
    }

    /** Says what trimming does; only Run changes files. */
    final void openTrimBrushes() {
        Runnable run = () -> {
            closeOperation();
            Set<Path> trimmed = TrimBrushes.run(window());
            if (!trimmed.isEmpty())
                brushImagesChanged(trimmed);
        };
        var effect = OverlayStyle.label(
                new JLabel("<html><div style='width:240px'>A trimmed brush paints larger at the "
                        + "same radius. Its shape stays: a brush longer than wide keeps some empty edge.</div></html>"),
                true);
        effect.setFont(OverlayStyle.font(Font.PLAIN, 13f));
        var warning = new JLabel("<html><div style='width:240px'>This changes the image files in WorldPainter's folder "
                + "\"brushes\". The originals are copied to \"brush backups\" beside it first.</div></html>");
        warning.setForeground(OverlayStyle.WARNING);
        warning.setFont(OverlayStyle.font(Font.PLAIN, 13f));
        openOperation(OperationPanel.create(componentName("TrimBrushes"), "Trim brushes",
                "Cuts the empty edges off all your custom brushes (PNG), so that a brush fills its radius.", effect,
                warning, this::closeOperation, "Run", run), null, run);
    }

    /** Paints and shows the brushes as their image files are now. */
    final void brushImagesChanged(Set<Path> images) {
        library.reload(images);
        BrushPicture.forgetAll();
        PreciseBrush.forgetImages();
        if (getBrush() instanceof PreciseBrush brush)
            brush.forgetImage();
        brushImagesReloaded();
        overlay.refresh();
    }

    /** Test and screenshot hook: other brushes than WorldPainter's palettes. */
    public final void setBrushLibrary(BrushLibrary library) {
        this.library = library;
    }

    /** The brush card follows WorldPainter's intensity... */
    @Override
    public void setLevel(float level) {
        super.setLevel(level);
        repaintHud();
    }

    /** ...and its radius and brush. */
    @Override
    protected void brushChanged(Brush brush) {
        Brush precise = PreciseBrush.of(brush);
        if (precise != brush) {
            setBrush(precise);
            return;
        }
        super.brushChanged(brush);
        if (brush == shownBrush) { // only another radius, which a placed brush does not follow
            (hasPlaced() ? card : overlay).repaint();
            return;
        }
        boolean onlyTurned = BrushPicture.unrotated(brush) == BrushPicture.unrotated(shownBrush);
        shownBrush = brush;
        overlay.refresh(); // the card's height follows the brush's name
        if (!onlyTurned) // a placed brush keeps its rotation
            placedChanged(false);
    }

    protected final void repaintHud() {
        if (overlay != null) // null while WorldPainter's constructor sets the first level
            overlay.repaint();
    }

    /** A message that fades after a moment. */
    protected final void showMessage(String text) {
        overlay.showTransientInfoText(text, INFO_MS);
    }

    // ---- menus and the operation panel ----

    public final JPopupMenu settingsMenu() {
        var menu = new JPopupMenu();
        addSettings(menu);
        menu.addSeparator();
        JMenuItem trim = item("Trim brushes...", componentName("TrimBrushes"), true, null, this::openTrimBrushes);
        trim.setToolTipText("Cuts the empty edges off your custom brushes' image files, so a brush fills its radius");
        menu.add(trim);
        menu.addSeparator();
        menu.add(item("Help...", componentName("Help"), true, null, this::showHelp));
        return menu;
    }

    public final JPopupMenu modeMenu() {
        var menu = new JPopupMenu();
        var group = new ButtonGroup();
        for (M choice : mode.getDeclaringClass().getEnumConstants()) {
            var item = new JRadioButtonMenuItem(choice.title(), choice == mode);
            item.setName(componentName("Mode." + choice.name()));
            item.setToolTipText(choice.tooltip());
            item.addActionListener(event -> setMode(choice));
            group.add(item);
            menu.add(item);
        }
        return menu;
    }

    protected static JMenuItem item(String text, String name, boolean enabled, String disabledHint, Runnable action) {
        var item = new JMenuItem(text);
        item.setName(name);
        item.setEnabled(enabled);
        if (!enabled)
            item.setToolTipText(disabledHint);
        item.addActionListener(event -> action.run());
        return item;
    }

    /**
     * Shows an operation panel below the toolbar.
     *
     * @param number
     *            what typing a number over the map sets while the panel is open, or
     *            null
     */
    protected final void openOperation(JPanel panel, TypedNumber number, Runnable apply) {
        closeOperation();
        keepTypedValue();
        operationPanel = panel;
        panelNumber = number;
        applyOperation = apply;
        overlay.showOperationPanel(panel);
    }

    protected final void closeOperation() {
        if (operationPanel == null)
            return;
        if (typing != null && typedNumber == panelNumber)
            endTyping();
        overlay.hideOperationPanel(operationPanel);
        operationPanel = null;
        panelNumber = null;
        applyOperation = null;
        overlay.repaint();
    }

    public final JPanel operationPanel() {
        return operationPanel;
    }

    // ---- keys ----

    /**
     * Keys over the map, as in the Path Tool: typing a number edits the open
     * panel's number or the mode's value (Enter confirms, Escape restores); Enter /
     * Escape apply / cancel the open panel, also from its own field; Tab cycles the
     * modes while no panel is open.
     */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (!isActive() || overlayView == null)
            return false;
        if (isShortcut(event))
            beforeCommand();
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
        if (picker.isVisible()) {
            boolean pressed = event.getID() == KeyEvent.KEY_PRESSED;
            if (pressed && code == KeyEvent.VK_ESCAPE)
                closePicker();
            else if (pressed && code == KeyEvent.VK_ENTER)
                picker.chooseSelected();
            else
                return false;
            return true;
        }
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
        if (hasPlaced() && code == KeyEvent.VK_Z && event.isControlDown()) {
            removePlaced(); // undo what is shown, which WorldPainter would take for a finished step
            return true;
        }
        if (cursorWorld == null || event.isControlDown() || event.isAltDown() || event.isMetaDown())
            return false;
        TypedNumber number = operationPanel != null ? panelNumber : modeNumber();
        if (number != null && NumericInput.startsTyping(code, event.getKeyChar())) {
            startTyping(number);
            return handleTyping(event);
        }
        if (code == KeyEvent.VK_TAB && !event.isShiftDown() && operationPanel == null) {
            setMode(nextMode());
            return true;
        }
        if (hasPlaced() && !event.isShiftDown())
            switch (code) {
                case KeyEvent.VK_ENTER -> {
                    applyPlacedNow();
                    return true;
                }
                case KeyEvent.VK_ESCAPE, KeyEvent.VK_DELETE -> {
                    if (placed().dragging()) {
                        if (placed().gauging())
                            modeNumber().set(placed().gaugeStart());
                        placed().cancelDrag();
                        placedChanged(true);
                    } else
                        removePlaced();
                    overlay.repaint();
                    return true;
                }
                default -> {
                }
            }
        if (code == KeyEvent.VK_ESCAPE && !event.isShiftDown() && placed() != null && placed().repeats()) {
            placed().forget();
            showMessage("Brush size and rotation");
            overlay.repaint();
            return true;
        }
        // WorldPainter has no shortcut on C alone
        if (code == KeyEvent.VK_C && !event.isShiftDown()) {
            setContour(!contour());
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
     * The value button: start typing the mode's value, as typing a digit over the
     * map does.
     */
    private void typeValue() {
        closeOperation();
        if (typing == null) {
            startTyping(modeNumber());
            overlay.refresh();
        }
    }

    private void startTyping(TypedNumber number) {
        typing = new NumericInput();
        typedNumber = number;
        typingRevert = number.value();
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
            boolean panel = typedNumber == panelNumber;
            endTyping();
            // Enter on the panel's number applies the panel, as in the Path Tool
            if (panel)
                applyOperation.run();
            return true;
        }
        if (typing.handleKey(code, event.getKeyChar(), event.isControlDown())) {
            typedNumber.set(typedValue());
            // a typed target is meant for the following strokes
            if (typedNumber == targetNumber)
                autoButton.setSelected(false);
            overlay.repaint();
        }
        return true;
    }

    /** The number as typed, before it is kept within the allowed range. */
    private double typedValue() {
        return typing.edited() ? typing.apply(typingRevert) : typingRevert;
    }

    /** Escape: the value, and Auto, as before typing. */
    private void cancelTyping() {
        typedNumber.set(typingRevert);
        autoButton.setSelected(typingAuto);
        endTyping();
    }

    private void endTyping() {
        typing = null;
        typedNumber = null;
        overlay.refresh();
    }

    /** Painting keeps the typed number, as a left click does in the Path Tool. */
    protected final void keepTypedValue() {
        if (typing != null && typedNumber != panelNumber)
            endTyping();
    }

    // ---- HUD texts ----

    /**
     * The number being typed, for the header at the top centre, with the value it
     * is kept to when out of range; null while not typing.
     */
    public final String header() {
        if (typing == null)
            return !hasPlaced()
                    ? null
                    : placed().gauging()
                            ? modeNumber().label() + ": " + modeNumber().text(modeNumber().value())
                            : placed().draggedHandle() == TransformBoxEditor.Handle.PIVOT ? null : placed().header();
        String text = typedNumber.label() + ": " + typedNumber.unit()
                + typing.display(typedNumber.digits(typingRevert));
        String result = typedNumber.text(typedNumber.value());
        return typedNumber.text(typedValue()).equals(result) ? text : text + " → " + result;
    }

    /**
     * How to use the tool right now, one line per action: the explanation beside
     * the brush card.
     */
    public final List<String> explanation() {
        if (typing != null) {
            String keep = typedNumber == panelNumber
                    ? "Enter: apply"
                    : "Enter or a stroke: keep the " + typedNumber.noun();
            String before = typedNumber.text(typingRevert);
            return List.of(keep,
                    "Esc: restore " + (typedNumber.unit().isEmpty() ? typedNumber.noun() + " " : "") + before);
        }
        if (operationPanel != null)
            return panelNumber == null
                    ? List.of("Enter: run · Esc: cancel")
                    : List.of("Type a number: " + panelNumber.noun(), "Enter: apply · Esc: cancel");
        var lines = new ArrayList<>(modeExplanation());
        if (modeNumber() != null)
            lines.add("Type a number: " + modeNumber().noun() + (picksNumber() ? " · Ctrl + left click: pick it" : ""));
        lines.add("Tab: " + nextMode().title() + " · C: " + (contour() ? "hide" : "show") + " contour");
        return lines;
    }

    // ---- WorldPainter's mouse handling ----

    /**
     * While the brush is placed rather than painted with, WorldPainter must not see
     * the buttons: it ends an undo step at every release.
     */
    @Override
    public void penButtonEvent(PButtonEvent event) {
        PButton.Type button = event.button.getType();
        if (placed() == null || button != PButton.Type.LEFT && button != PButton.Type.RIGHT)
            super.penButtonEvent(event);
    }

    /**
     * Instead of {@link #penButtonEvent} where WorldPainter has no tablet support.
     */
    @Override
    public void mousePressed(MouseEvent event) {
        if (placed() == null)
            super.mousePressed(event);
    }

    @Override
    public void mouseReleased(MouseEvent event) {
        if (placed() == null)
            super.mouseReleased(event);
    }

    /** WorldPainter autosaves next, for example. */
    @Override
    public void interrupt() {
        super.interrupt();
        AwtUtils.doOnEventThreadAndWait(this::beforeCommand);
    }

    /**
     * WorldPainter may save or export the world or end the undo step next, and it
     * only tells for some of that: the terrain must not contain a mountain that is
     * not applied. It shows again when the mouse is back over the map.
     */
    private void beforeCommand() {
        if (!hasPlaced())
            return;
        placed().cancelDrag();
        hidePlaced();
        interrupted = true;
    }

    private static boolean isShortcut(KeyEvent event) {
        return event.getID() == KeyEvent.KEY_PRESSED
                && (event.isControlDown() || event.isAltDown() || event.isMetaDown()) && switch (event.getKeyCode()) {
                    case KeyEvent.VK_CONTROL, KeyEvent.VK_ALT, KeyEvent.VK_META, KeyEvent.VK_SHIFT,
                            KeyEvent.VK_ALT_GRAPH ->
                        false;
                    default -> true;
                };
    }

    /**
     * Runs something else that reads or changes the terrain, as a macro, on any
     * thread: a running stroke ends, and a brush that is not applied stays off the
     * terrain until {@code task} is done.
     */
    public static <T> T withoutPlaced(Supplier<T> task) {
        OTHERS_AT_WORK.incrementAndGet();
        try {
            BrushTool<?> tool = active;
            if (tool != null)
                tool.interrupt();
            return task.get();
        } finally {
            OTHERS_AT_WORK.decrementAndGet();
        }
    }

    /**
     * WorldPainter asks to save when its window closes, and whatever is pressed
     * outside the map may change or save the terrain.
     */
    private void onEventAnywhere(AWTEvent event) {
        if (event.getID() == WindowEvent.WINDOW_CLOSING || event.getID() == MouseEvent.MOUSE_PRESSED
                && event.getSource() instanceof Component source && !isOnMap(source))
            beforeCommand();
    }

    /** On the map, or in a menu opened there. */
    private boolean isOnMap(Component component) {
        for (Component at = component; at != null; at = at instanceof JPopupMenu menu
                ? menu.getInvoker()
                : at.getParent())
            if (at == overlayView)
                return true;
        return false;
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
        closePicker();
        if (placed() != null)
            placed().cancelDrag();
        hidePlaced(); // the node stays for when the tool is chosen again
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
        Toolkit.getDefaultToolkit()
                .addAWTEventListener(commands, AWTEvent.MOUSE_EVENT_MASK | AWTEvent.WINDOW_EVENT_MASK);
        active = this;
        view.addMouseListener(mapMouse);
        view.addMouseMotionListener(mapMouse);
        view.add(overlay);
        view.setComponentZOrder(overlay, 0);
        Dimension dimension = viewDimension();
        if (dimension != null && target == null)
            setTarget(initialTarget(dimension));
        resizeOverlay();
        overlay.refresh();
        placedChanged(true);
        showWorldPaintersOutline();
        overlay.showOverlayText(getName());
    }

    /**
     * A brush that is placed does not paint at the mouse. WorldPainter hides the
     * outline itself when the tool ends.
     */
    private void showWorldPaintersOutline() {
        if (overlayView != null)
            overlayView.setDrawBrush(placed() == null);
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
        Toolkit.getDefaultToolkit().removeAWTEventListener(commands);
        if (active == this)
            active = null;
        overlayView.removeMouseListener(mapMouse);
        overlayView.removeMouseMotionListener(mapMouse);
        overlayView.removeComponentListener(resizeListener);
        overlayView.remove(overlay);
        overlayView.repaint();
        overlay.setMapView(null);
        overlayView = null;
    }

    /** The window a dialog of the tool belongs to, or null. */
    protected final Window window() {
        return overlayView == null ? null : SwingUtilities.getWindowAncestor(overlayView);
    }

    /** Test and screenshot hook: the mouse is over this map block. */
    public final void hover(Point world) {
        cursorWorld = world;
        overlay.repaint();
    }

    /** Screenshot hook: drops the fading message (mode switched, target picked). */
    public final void clearMessage() {
        overlay.clearInfoText();
    }

    // ---- the floating HUD ----

    private class HudOverlay extends MapToolOverlay
    {
        /**
         * Between groups of the toolbar, and around the HUD, as in the Path and City
         * Tools.
         */
        private static final int GAP = 8;
        /** Between buttons that belong together (the target and Auto). */
        private static final int PAIR_GAP = 4;

        /** Of the brush's lines during a stroke. */
        private static final float PAINTING_OPACITY = 0.5f;
        /**
         * Pixels of the lines' image; for larger lines it is enlarged.
         */
        private static final int MAX_STAMP = 2000;

        /**
         * The brush's lines as they were drawn last; moving the mouse only moves them.
         */
        private Stamp stamped;
        private BufferedImage stampImage;
        private boolean drawing;

        /**
         * @param reachX
         *            pixels from the middle to the side of the brush; negative if
         *            mirrored
         */
        private record Stamp(BrushPicture picture, int peak, double reachX, double reachY, double degrees, double scale,
                boolean blurry) {
            /**
             * From the middle to the side of an image that fits it however it is turned.
             */
            int half() {
                return (int) Math.ceil(Math.hypot(reachX, reachY)) + 3;
            }

            /** Pixels of its image per pixel of the view. */
            double sharpness() {
                return Math.min(scale, MAX_STAMP / (2.0 * half()));
            }

            Color footColour() {
                return blurry ? OverlayStyle.WARNING.darker() : OverlayStyle.MAP_INACTIVE_ON_DARK;
            }

            Color colour() {
                return blurry ? OverlayStyle.WARNING : OverlayStyle.ACCENT_HOVER;
            }

            /** The lines turned and at their size, around (0, 0). */
            Shape place(Shape lines) {
                var place = AffineTransform.getRotateInstance(Math.toRadians(degrees));
                place.scale(reachX, reachY);
                return place.createTransformedShape(lines);
            }
        }

        HudOverlay(String icon) {
            super(MapToolOverlay.overlayIcon(icon));
        }

        /**
         * Buttons follow the mode: the value shows in the modes with one, Auto only in
         * the Flatten modes.
         */
        void refresh() {
            valueButton.setVisible(modeNumber() != null);
            autoButton.setVisible(mode.flattens());
            mergeButton.setVisible(placed() != null);
            contourButton.setText(placed() == null ? "Contour" : null); // room for the placed brush's buttons
            mergeButton.setText(addsToTerrain() ? "Add to terrain" : "Raise from bottom");
            for (JButton button : List.of(editorButton, removeButton, applyButton))
                button.setVisible(hasPlaced());
            if (hasPlaced())
                editorButton.setContent("Editor: " + placed().editor().shortTitle,
                        LucideIcons.icon(placed().editor().icon, 16, OverlayStyle.TEXT));
            layoutToolbar();
        }

        private void layoutToolbar() {
            // two characters in from the left: WorldPainter draws an icon in the view's
            // top left corner
            int x = GAP + 2 * settingsButton.getFontMetrics(settingsButton.getFont()).charWidth('M');
            x = place(modeButton, x) + GAP;
            x = place(settingsButton, x) + GAP;
            for (PathTool.DropdownButton dropdown : dropdowns)
                x = place(dropdown, x) + GAP;
            x = place(contourButton, x) + GAP;
            if (valueButton.isVisible())
                x = place(valueButton, x) + PAIR_GAP;
            if (autoButton.isVisible())
                place(autoButton, x);
            if (mergeButton.isVisible())
                x = place(mergeButton, x - PAIR_GAP + GAP) + GAP;
            if (applyButton.isVisible()) {
                x = place(editorButton, x) + GAP;
                editorButton.validate();
                x = place(removeButton, x) + PAIR_GAP;
                place(applyButton, x);
            }
            settingsButton.validate();
            modeButton.validate();
            dropdowns.forEach(Component::validate);
            card.setVisible(getBrush() != null);
            card.setBounds(new Rectangle(new Point(GAP, toolbarBottom() + GAP), card.getPreferredSize()));
            layoutOverlayText();
            layoutOperationPanel();
            if (picker.isVisible())
                picker.setBounds(0, 0, getWidth(), getHeight());
            repaint();
        }

        /** In the middle of the toolbar, which is as high as the mode button. */
        private int place(JComponent control, int x) {
            var size = control.getPreferredSize();
            int height = control == modeButton ? size.height : settingsButton.getPreferredSize().height;
            control.setBounds(x, GAP + (modeButton.getPreferredSize().height - height) / 2, size.width, height);
            return x + control.getWidth();
        }

        int toolbarBottom() {
            return modeButton.getY() + modeButton.getHeight();
        }

        /** Operation panels go below the brush card. */
        @Override
        protected int operationPanelTop() {
            return card.isVisible() ? card.getY() + card.getHeight() + GAP : toolbarBottom() + GAP;
        }

        @Override
        public void setBounds(int x, int y, int width, int height) {
            super.setBounds(x, y, width, height);
            layoutToolbar();
        }

        /** Mouse-transparent like the base overlay, except over the HUD controls. */
        @Override
        public boolean contains(int x, int y) {
            if (picker.isVisible() || operationPanelContains(x, y))
                return true;
            for (Component control : getComponents())
                if ((control instanceof AbstractButton || control == card) && control.isVisible()
                        && control.getBounds().contains(x, y))
                    return true;
            return false;
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                if (overlayView != null) {
                    var lineGraphics = (Graphics2D) g.create();
                    paintBrush(lineGraphics);
                    lineGraphics.dispose();
                }
                super.paintComponent(graphics);
                if (overlayView == null)
                    return;
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                if (hasPlaced() && !picker.isVisible())
                    paintPlaced(g);
                int right = paintExplanation(g, explanation());
                String header = header();
                if (header != null)
                    paintHeader(g, header, right + GAP);
                paintReadout(g);
            } finally {
                g.dispose();
            }
        }

        /**
         * The brush's contour lines where it paints; WorldPainter's own outline only
         * shows the square around it.
         */
        private void paintBrush(Graphics2D g) {
            Brush brush = getBrush();
            if (!hasPlaced() && cursorWorld == null || brush == null || picker.isVisible() || !contour())
                return;
            BrushPicture picture = BrushPicture.of(brush, BrushPicker.peak(), this);
            if (picture == null)
                return; // painted once it is read
            PlacedBrush.Node node = cursorWorld == null ? shownNode(0, 0) : shownNode(cursorWorld.x, cursorWorld.y);
            // the block in the middle has no half
            double reach = (node.radius() + 0.5) * pixelsPerBlock();
            var centre = toView(node.centre());
            if (painting())
                g.setComposite(AlphaComposite.SrcOver.derive(PAINTING_OPACITY));
            int x = (int) Math.round(centre.x), y = (int) Math.round(centre.y);
            var wanted = new Stamp(picture, contourHeight(), reach * node.scaleX(), reach * node.scaleY(),
                    -node.degrees(), g.getTransform().getScaleX(), shownRadius() > picture.sharpRadius);
            if (!wanted.equals(stamped))
                draw(wanted);
            if (stamped == null || stamped.picture != picture || stamped.reachX == 0 || stamped.reachY == 0)
                return; // painted once they are drawn
            var place = AffineTransform.getTranslateInstance(x, y);
            if (!wanted.equals(stamped)) { // a new size, as from the mouse wheel: the last image stretched to it
                place.rotate(Math.toRadians(wanted.degrees));
                place.scale(wanted.reachX / stamped.reachX, wanted.reachY / stamped.reachY);
                place.rotate(-Math.toRadians(stamped.degrees));
            }
            place.translate(-stamped.half(), -stamped.half());
            place.scale(1 / stamped.sharpness(), 1 / stamped.sharpness());
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(stampImage, place, null);
        }

        /**
         * In the background, one at a time: the repaint afterwards asks for the size
         * wanted by then, so turning the mouse wheel skips the sizes in between.
         */
        private void draw(Stamp wanted) {
            if (drawing)
                return;
            drawing = true;
            BrushPicture.inBackground(() -> {
                BrushContours.Lines lines = wanted.picture.contours(wanted.peak,
                        2 * Math.max(Math.abs(wanted.reachX), Math.abs(wanted.reachY)));
                BufferedImage image = image(wanted, lines);
                SwingUtilities.invokeLater(() -> {
                    stampImage = image;
                    stamped = wanted;
                    drawing = false;
                    repaint();
                });
            });
        }

        private static BufferedImage image(Stamp stamp, BrushContours.Lines lines) {
            double sharpness = stamp.sharpness();
            int half = stamp.half(), pixels = (int) Math.ceil(2 * half * sharpness);
            var image = new BufferedImage(pixels, pixels, BufferedImage.TYPE_INT_ARGB_PRE);
            var g = image.createGraphics();
            g.scale(sharpness, sharpness);
            g.translate(half, half);
            Shape foot = stamp.place(lines.foot()), heights = stamp.place(lines.heights());
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            // a dark edge keeps the light lines visible on snow and sand
            g.setColor(OverlayStyle.OUTLINE);
            float thin = (float) Math.max(1.2, 1 / sharpness); // not lost in an image that will be enlarged
            g.setStroke(new BasicStroke(thin + 1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(foot);
            g.draw(heights);
            g.setStroke(new BasicStroke(thin, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(stamp.footColour());
            g.draw(foot);
            g.setColor(stamp.colour());
            g.draw(heights);
            g.dispose();
            return image;
        }

        /** The placed brush's square with its handles, and the node in its middle. */
        private void paintPlaced(Graphics2D g) {
            Point2D.Double node = nodeInView();
            if (!addsToTerrain())
                paintAnchor(g, node);
            if (placed().editor() == PlacedBrush.Editor.TRANSFORM) {
                boolean dragsHandle = placed().dragging() && placed().draggedHandle() != null;
                TransformBoxEditor.paint(g, placedBox(), false, true, null,
                        dragsHandle
                                ? new TransformBoxEditor.Hit(placed().draggedHandle(),
                                        hoveredHandle == null ? 0 : hoveredHandle.axis())
                                : hoveredHandle);
            } else {
                TransformBoxEditor.ShownBox outline = placedBox();
                g.setStroke(new BasicStroke(1.5f));
                g.setColor(OverlayStyle.TEXT);
                g.draw(outline.frame().createTransformedShape(outline.box()));
                Float ground = groundAtFoot();
                if (ground != null)
                    paintGauge(g, node, ground);
            }
            double size = hoveredNode ? 12 : 8;
            g.setColor(OverlayStyle.OUTLINE);
            g.fill(new Ellipse2D.Double(node.x - size / 2 - 2, node.y - size / 2 - 2, size + 4, size + 4));
            g.setColor(OverlayStyle.ACCENT);
            g.fill(new Ellipse2D.Double(node.x - size / 2, node.y - size / 2, size, size));
            g.setFont(OverlayStyle.font(Font.BOLD, 13f));
            int height = g.getFontMetrics().getHeight() + 6, top = (int) node.y - 14 - height;
            paintAboveNode(g, sizeText(), OverlayStyle.TEXT, node, top, height);
            String detail = detailText();
            if (detail != null)
                paintAboveNode(g, detail, detailColour(), node, top - height - 2, height);
        }

        private void paintAboveNode(Graphics2D g, String text, Color colour, Point2D.Double node, int top, int height) {
            int width = g.getFontMetrics().stringWidth(text) + 12;
            // the gauge is on the right
            double left = placed().editor() == PlacedBrush.Editor.STRENGTH
                    ? node.x + GAUGE_OFFSET - GAP - width
                    : node.x - width / 2.0;
            paintNote(g, text, colour, (int) left, top, height);
        }

        /** Orange as the lines, once a pixel is larger than a block. */
        private Color detailColour() {
            return sizeWarning() == null ? OverlayStyle.TEXT : OverlayStyle.WARNING;
        }

        /** The anchor and the height of the ground there, as the Path Tool's pivot. */
        private void paintAnchor(Graphics2D g, Point2D.Double node) {
            boolean active = placed().draggedHandle() == TransformBoxEditor.Handle.PIVOT
                    || hoveredHandle != null && hoveredHandle.handle() == TransformBoxEditor.Handle.PIVOT;
            Point2D.Double at = anchorInView();
            PathTool.strokeHandle(g, new Line2D.Double(node, at), 1f);
            PathTool.paintIconHandle(g, "crosshair", at, 0, active);
            if (active || placed().anchor() != null) {
                Float ground = groundAtFoot();
                PathTool.paintHandleLabel(g,
                        ground == null ? "off the map" : "rises from " + digits(Math.round(ground * 10) / 10.0), at);
            }
        }

        private void paintGauge(Graphics2D g, Point2D.Double node, float ground) {
            float strength = (float) modeNumber().value(), peak = ground + strength;
            Dimension dimension = viewDimension();
            String label = PathTool.heightLabel(ground, strength);
            if (peak > dimension.getMaxHeight() - 1)
                label += ", cut off at the map's top";
            else if (peak < dimension.getMinHeight())
                label += ", cut off at the map's bottom";
            PathTool.paintHeightGauge(g, node, GAUGE_OFFSET, ground, strength * gaugeScale(), label,
                    hoveredGauge || placed().gauging());
        }

        /**
         * How to use the tool, in a box beside the brush card.
         *
         * @return its right edge
         */
        private int paintExplanation(Graphics2D g, List<String> lines) {
            g.setFont(OverlayStyle.font(Font.PLAIN, 14f));
            FontMetrics metrics = g.getFontMetrics();
            int padding = 8, lineHeight = metrics.getHeight();
            int width = lines.stream().mapToInt(metrics::stringWidth).max().orElse(0) + 2 * padding;
            int x = card.isVisible() ? card.getX() + card.getWidth() + GAP : GAP, y = toolbarBottom() + GAP;
            OverlayStyle.paintSurface(g, x, y, width, lines.size() * lineHeight + padding, OverlayStyle.SURFACE);
            g.setColor(OverlayStyle.TEXT);
            for (int i = 0; i < lines.size(); i++)
                g.drawString(lines.get(i), x + padding, y + padding / 2 + i * lineHeight + metrics.getAscent());
            return x + width;
        }

        /** Blender-like header box at the top centre, below the toolbar. */
        private void paintHeader(Graphics2D g, String text, int left) {
            g.setFont(OverlayStyle.font(Font.BOLD, 16.5f));
            FontMetrics metrics = g.getFontMetrics();
            int padding = 8;
            int width = metrics.stringWidth(text) + 2 * padding, height = metrics.getHeight() + padding;
            int x = Math.max((getWidth() - width) / 2, left), y = toolbarBottom() + GAP;
            OverlayStyle.paintSurface(g, x, y, width, height, OverlayStyle.SURFACE);
            g.setColor(OverlayStyle.TEXT);
            g.drawString(text, x + padding, y + padding / 2 + metrics.getAscent());
        }

        /** What is under the mouse (the brush centre while painting). */
        private void paintReadout(Graphics2D g) {
            Point world = cursorWorld;
            Dimension dimension = getDimension();
            if (world == null || dimension == null || !Positions.onMap(dimension, world.x, world.y))
                return;
            Point at = overlayView.worldToView(world.x, world.y);
            g.setFont(OverlayStyle.font(Font.PLAIN, 13f));
            String warning = sizeWarning();
            boolean brush = !hasPlaced() && getBrush() != null; // a placed one has them at its node
            String detail = brush ? detailText() : null;
            int height = g.getFontMetrics().getHeight() + 6, step = height + 2;
            int lines = 1 + (detail == null ? 0 : 1) + (brush ? 1 : 0) + (warning == null ? 0 : 1);
            int y = Math.min(at.y + 22, getHeight() - lines * step - GAP);
            if (detail != null) {
                paintNote(g, detail, detailColour(), at.x + 18, y, height);
                y += step;
            }
            if (brush) {
                paintNote(g, sizeText(), OverlayStyle.TEXT, at.x + 18, y, height);
                y += step;
            }
            paintNote(g, readout(dimension, world.x, world.y), OverlayStyle.TEXT, at.x + 18, y, height);
            if (warning != null)
                paintNote(g, warning, OverlayStyle.WARNING, at.x + 18, y + step, height);
        }

        private void paintNote(Graphics2D g, String text, Color colour, int left, int y, int height) {
            FontMetrics metrics = g.getFontMetrics();
            int padding = 6, width = metrics.stringWidth(text) + 2 * padding;
            int x = Math.min(left, getWidth() - width - GAP);
            OverlayStyle.paintSurface(g, x, y, width, height, OverlayStyle.SURFACE);
            g.setColor(colour);
            g.drawString(text, x + padding, y + padding / 2 + metrics.getAscent());
        }
    }

    /**
     * What to expect when the brush is larger than its image, or null; also null
     * while the image is being read.
     */
    public final String sizeWarning() {
        if (getBrush() == null)
            return null;
        BrushPicture picture = BrushPicture.of(getBrush(), BrushPicker.peak(), overlay);
        return picture == null || shownRadius() <= picture.sharpRadius
                ? null
                : "Brush image too small: painted detail gets blurry above radius " + picture.sharpRadius;
    }
}

package org.ironsight.wpplugin.macromachine.Layers.PathBuilder;

import static org.ironsight.wpplugin.macromachine.i18n.Texts.tr;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import javax.swing.Box;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import org.ironsight.wpplugin.macromachine.Gui.DialogStyle;
import org.ironsight.wpplugin.macromachine.Gui.OverlayStyle;

/**
 * The Path Tool's Riverbed view: the bed's form in the {@link RiverbedEditor},
 * and its depth in blocks or by how many times the river is wider than deep; or
 * neither, for a node that gets both from its neighbors.
 */
public class RiverbedSettings extends JPanel
{
    private static final int BLOCKS = 0, TIMES_AS_WIDE = 1;

    private final RiverbedEditor editor = new RiverbedEditor();
    private final SpinnerNumberModel depth = new SpinnerNumberModel(1d, 1d, 1000d, 1d);
    private final JSpinner depthSpinner = new JSpinner(depth);
    private final JComboBox<String> unit = new JComboBox<>(
            new String[]{tr("pathTool.riverbed.unit.blocks"), tr("pathTool.riverbed.unit.ratio")});
    private final JCheckBox fromNeighbors = new JCheckBox(tr("pathTool.riverbed.automatic"));
    private Runnable onEdit = () -> {
    };
    /** True while a riverbed is put into the controls: that is no edit. */
    private boolean showing;

    public RiverbedSettings() {
        super(new BorderLayout());
        setName("PathTool.Riverbed");
        var label = new JLabel(tr("pathTool.riverbed.depth"));
        depthSpinner.setName("PathTool.RiverDepth");
        unit.setName("PathTool.RiverDepthUnit");
        for (var component : new JComponent[]{label, depthSpinner, unit})
            component.setToolTipText(tr("pathTool.riverbed.depth.tooltip"));
        // on the right: WorldPainter draws its own overlay over the map's bottom left
        var row = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 4));
        fromNeighbors.setName("PathTool.RiverbedFromNeighbors");
        fromNeighbors.setToolTipText(tr("pathTool.riverbed.automatic.tooltip"));
        fromNeighbors.setFocusable(false);
        row.add(fromNeighbors);
        row.add(Box.createHorizontalStrut(DialogStyle.GAP));
        row.add(label);
        row.add(depthSpinner);
        row.add(unit);
        add(editor);
        add(row, BorderLayout.SOUTH);
        DialogStyle.apply(this);
        setOpaque(false);
        ((JSpinner.DefaultEditor) depthSpinner.getEditor()).getTextField().setColumns(4);
        for (String property : new String[]{RiverbedEditor.RIVERBED, RiverbedEditor.RIVER_WIDTH,
                RiverbedEditor.DRAGGING})
            editor.addPropertyChangeListener(property, event -> edited());
        depth.addChangeListener(event -> depthEdited());
        unit.addActionListener(event -> unitChosen());
        fromNeighbors.addActionListener(event -> {
            enableControls();
            onEdit.run();
        });
        showDepth();
    }

    public RiverbedEditor editor() {
        return editor;
    }

    /**
     * Called after every edit, also while the mouse still drags
     * ({@link RiverbedEditor#dragging}), and when it lets go.
     */
    void onEdit(Runnable listener) {
        onEdit = listener;
    }

    /** Whether the node has no form and depth of its own. */
    boolean fromNeighbors() {
        return fromNeighbors.isSelected();
    }

    private void enableControls() {
        boolean own = editor.isEnabled() && !fromNeighbors();
        editor.setInherited(fromNeighbors());
        depthSpinner.setEnabled(own);
        unit.setEnabled(own);
    }

    /**
     * Shows a node's bed, {@code inherited} from its neighbors or its own.
     * {@code editable}: else only its blocks.
     */
    void show(Riverbed riverbed, boolean inherited, float radius, int waterLevel, boolean editable) {
        showing = true;
        try {
            editor.setRadius(radius);
            editor.setWaterLevel(waterLevel);
            editor.setRiverbed(riverbed);
            editor.setEnabled(editable);
            fromNeighbors.setEnabled(editable);
            fromNeighbors.setSelected(inherited);
            enableControls();
            showDepth();
        } finally {
            showing = false;
        }
    }

    private void edited() {
        if (showing)
            return;
        showing = true;
        try {
            showDepth();
        } finally {
            showing = false;
        }
        onEdit.run();
    }

    private void showDepth() {
        var shown = editor.riverbed().depth();
        unit.setSelectedIndex(shown.absoluteDepth() ? BLOCKS : TIMES_AS_WIDE);
        depth.setMinimum(shown.absoluteDepth() ? 1d : 0.01);
        depth.setMaximum(shown.absoluteDepth() ? (double) RiverDepth.MAX_BLOCKS : 1000d);
        depth.setStepSize(shown.absoluteDepth() ? 1d : 0.5d);
        depth.setValue(shown.absoluteDepth() ? (double) shown.depth() : 1d / shown.depth());
    }

    private void depthEdited() {
        if (showing)
            return;
        double value = depth.getNumber().doubleValue();
        boolean absolute = editor.riverbed().depth().absoluteDepth();
        setDepth(new RiverDepth((float) (absolute ? value : 1 / value), absolute));
    }

    /** The same depth in the other unit, for the river as wide as it is shown. */
    private void unitChosen() {
        boolean absolute = unit.getSelectedIndex() == BLOCKS;
        var before = editor.riverbed().depth();
        if (showing || before.absoluteDepth() == absolute)
            return;
        float width = editor.riverWidth();
        setDepth(RiverDepth.ofBlocks(before.blocks(width), absolute, width));
    }

    private void setDepth(RiverDepth changed) {
        editor.setRiverbed(new Riverbed(editor.riverbed().shape(), changed));
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        OverlayStyle.paintSurface((Graphics2D) graphics, 0, 0, getWidth(), getHeight(), OverlayStyle.SURFACE);
    }
}

package org.ironsight.wpplugin.macromachine.Gui;

import static org.ironsight.wpplugin.macromachine.i18n.Texts.tr;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.FlowLayout;
import java.awt.Font;
import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;

/**
 * The small floating panel of a map tool operation (Path Tool: Subdivide,
 * Randomize position, ...; City Tool: Randomize rotation, ...), like Blender's
 * "Adjust Last Operation": a title, the operation's controls, an optional note
 * and Cancel / Apply. {@link MapToolOverlay#showOperationPanel} places it below
 * the tool's toolbar.
 */
public final class OperationPanel
{
    /** Width the description wraps at (px). */
    static final int DESCRIPTION_WIDTH = 240;

    private OperationPanel() {
    }

    /**
     * @param namePrefix
     *            component names: {@code <prefix>.OperationPanel},
     *            {@code <prefix>.OperationCancel}, {@code <prefix>.OperationApply}
     * @param description
     *            what Apply will do, in a sentence or two: shown under the title
     * @param note
     *            shown above the buttons (e.g. a warning), or {@code null}
     */
    public static JPanel create(String namePrefix, String title, String description, JComponent controls,
            JComponent note, Runnable cancel, Runnable apply) {
        return create(namePrefix, title, description, controls, note, cancel, tr("common.apply"), apply);
    }

    /**
     * @param applyText
     *            on the button that does it, instead of "Apply"
     */
    public static JPanel create(String namePrefix, String title, String description, JComponent controls,
            JComponent note, Runnable cancel, String applyText, Runnable apply) {
        JPanel panel = new OverlayStyle.SurfacePanel(new BorderLayout(8, 8));
        panel.setName(namePrefix + ".OperationPanel");
        var heading = new JLabel(title);
        heading.setForeground(OverlayStyle.TEXT);
        heading.setFont(OverlayStyle.font(Font.BOLD, 15f));
        var explanation = new JLabel("<html><div style='width:" + DESCRIPTION_WIDTH + "px'>"
                + description.replace("&", "&amp;").replace("<", "&lt;") + "</div></html>");
        explanation.setName(namePrefix + ".OperationDescription");
        OverlayStyle.label(explanation, true);
        explanation.setFont(OverlayStyle.font(Font.PLAIN, 13f));
        var top = new JPanel(new BorderLayout(0, 4));
        top.setOpaque(false);
        top.add(heading, BorderLayout.NORTH);
        top.add(explanation, BorderLayout.CENTER);
        panel.add(top, BorderLayout.NORTH);
        styleControls(controls);
        panel.add(controls, BorderLayout.CENTER);
        var buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        buttons.setOpaque(false);
        var cancelButton = OverlayStyle.button(new JButton(tr("common.cancel")));
        cancelButton.setName(namePrefix + ".OperationCancel");
        cancelButton.addActionListener(event -> cancel.run());
        var applyButton = OverlayStyle.primaryButton(new JButton(applyText));
        applyButton.setName(namePrefix + ".OperationApply");
        applyButton.addActionListener(event -> apply.run());
        buttons.add(cancelButton);
        buttons.add(applyButton);
        var south = new JPanel(new BorderLayout(0, 4));
        south.setOpaque(false);
        if (note != null)
            south.add(note, BorderLayout.NORTH);
        south.add(buttons, BorderLayout.SOUTH);
        panel.add(south, BorderLayout.SOUTH);
        return panel;
    }

    /**
     * The panel's component named {@code name} (e.g. its Apply button), or
     * {@code null}.
     */
    public static Component find(Container container, String name) {
        for (Component child : container.getComponents()) {
            if (name.equals(child.getName()))
                return child;
            if (child instanceof Container inner) {
                var found = find(inner, name);
                if (found != null)
                    return found;
            }
        }
        return null;
    }

    /**
     * Controls on the panel's dark surface: labels muted light text, checkboxes the
     * dialog look, other buttons pills.
     */
    public static void styleControls(Container container) {
        // the controls may be a bare text (a note), not a panel of them
        if (container instanceof JLabel label) {
            styleLabel(label);
            return;
        }
        if (container instanceof JComponent component && !(container instanceof JSpinner))
            component.setOpaque(false);
        for (Component child : container.getComponents()) {
            if (child instanceof JLabel label)
                styleLabel(label);
            else if (child instanceof JCheckBox box)
                DialogStyle.checkBox(box);
            else if (child instanceof AbstractButton button)
                OverlayStyle.button(button);
            else if (child instanceof Container inner && !(child instanceof JSpinner))
                styleControls(inner);
        }
    }

    /**
     * Takes over what was typed into the spinners in {@code component} (Apply by
     * Enter or button does not wait for the field to lose focus); unparsable text
     * keeps the last valid value, as a spinner does on focus loss.
     */
    public static void commitSpinnerEdits(Component component) {
        if (component instanceof JSpinner spinner) {
            try {
                spinner.commitEdit();
            } catch (java.text.ParseException ignored) {
                // keep the last valid value
            }
        } else if (component instanceof Container container)
            for (Component child : container.getComponents())
                commitSpinnerEdits(child);
    }

    /** Texts on the panel: muted light text (unless coloured on purpose). */
    private static void styleLabel(JLabel label) {
        label.setOpaque(false);
        if (label.getForeground() == null || label.getForeground() instanceof javax.swing.plaf.UIResource)
            OverlayStyle.label(label, true);
    }
}

package org.ironsight.wpplugin.macromachine.operations.FileIO;

import static org.ironsight.wpplugin.macromachine.i18n.Texts.tr;

import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import org.ironsight.wpplugin.macromachine.Gui.TreeView.DisplayUnitRenderer;
import org.ironsight.wpplugin.macromachine.Gui.TreeView.MacroTreePanel;
import org.ironsight.wpplugin.macromachine.operations.Macro;
import org.ironsight.wpplugin.macromachine.operations.MappingAction;
import org.ironsight.wpplugin.macromachine.operations.SaveableAction;
import org.ironsight.wpplugin.macromachine.operations.ValueProviders.AnnotationSetter;
import org.ironsight.wpplugin.macromachine.operations.ValueProviders.NibbleLayerSetter;
import org.pepsoft.worldpainter.layers.PineForest;

public class FileConflictResolverDialog extends JDialog
{

    private boolean overwrite = false;
    private boolean remember = false;

    public FileConflictResolverDialog(JFrame owner, SaveableAction original, SaveableAction imported) {
        // Create a modal dialog
        super(owner, tr("macro.conflict.title"), true);
        init(owner, original, imported);
    }

    public FileConflictResolverDialog(JDialog owner, SaveableAction original, SaveableAction imported) {
        // Create a modal dialog
        super(owner, tr("macro.conflict.title"), true);
        init(owner, original, imported);
    }

    public static void main(String[] args) {
        // Example usage
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame();
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            frame.setSize(400, 300);
            frame.setVisible(true);

            MappingAction a = MappingAction.getNewEmptyAction()
                    .withName("Paint trees on cyan v1")
                    .withInput(new AnnotationSetter())
                    .withOutput(new NibbleLayerSetter(PineForest.INSTANCE, false));
            FileConflictResolverDialog dialog = new FileConflictResolverDialog(frame, a,
                    a.withName("Paint trees on cyan v2"));
            dialog.setVisible(true);
        });
    }

    private void init(Component owner, SaveableAction original, SaveableAction imported) {
        setMinimumSize(new Dimension(300, 150));

        setLayout(new BorderLayout());
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        JPanel panel = new JPanel(new BorderLayout());
        panel.setBorder(new EmptyBorder(10, 20, 10, 20));
        this.add(panel);

        JPanel center = new JPanel(new GridLayout(3, 1));
        JPanel originalPanel = (JPanel) new DisplayUnitRenderer(MacroTreePanel::isValidItem).renderFor(original, false);
        originalPanel.setBorder(BorderFactory.createTitledBorder(tr("macro.conflict.existing")));
        JPanel importedPanel = (JPanel) new DisplayUnitRenderer(MacroTreePanel::isValidItem).renderFor(imported, false);
        importedPanel.setBorder(BorderFactory.createTitledBorder(tr("macro.conflict.imported")));

        JLabel conflictLabel = new JLabel(
                tr(original instanceof Macro ? "macro.conflict.macro" : "macro.conflict.action"),
                SwingConstants.CENTER);
        center.add(conflictLabel);
        center.add(originalPanel);
        center.add(importedPanel);
        // Create a panel for the buttons
        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.CENTER));

        // Create the Overwrite button
        JButton overwriteButton = new JButton(tr("macro.conflict.overwrite"));
        overwriteButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                overwrite = true;
                dispose(); // Close the dialog
            }
        });

        // Create the Skip button
        JButton skipButton = new JButton(tr("macro.conflict.skip"));
        skipButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                overwrite = false;
                dispose(); // Close the dialog
            }
        });

        JCheckBox remeberButton = new JCheckBox(tr("macro.conflict.remember"));

        remeberButton.addActionListener(a -> {
            remember = remeberButton.isSelected();
        });
        // Add buttons to the button panel
        buttonPanel.add(overwriteButton);
        buttonPanel.add(skipButton);
        buttonPanel.add(remeberButton);

        // Add components to the dialog
        panel.add(center, BorderLayout.CENTER);
        panel.add(buttonPanel, BorderLayout.SOUTH);

        // Center the dialog relative to the owner frame
        setLocationRelativeTo(owner);
        pack();
    }

    public boolean isOverwrite() {
        return overwrite;
    }

    public boolean isRemember() {
        return remember;
    }
}

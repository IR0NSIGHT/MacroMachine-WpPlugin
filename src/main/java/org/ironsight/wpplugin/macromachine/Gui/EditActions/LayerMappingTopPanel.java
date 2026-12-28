package org.ironsight.wpplugin.macromachine.Gui.EditActions;

import static org.ironsight.wpplugin.macromachine.i18n.Texts.tr;

import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.util.Arrays;
import javax.swing.*;
import org.ironsight.wpplugin.macromachine.operations.MappingAction;
import org.ironsight.wpplugin.macromachine.operations.MappingPoint;
import org.ironsight.wpplugin.macromachine.operations.ProviderType;
import org.ironsight.wpplugin.macromachine.operations.ValueProviders.ActionFilterIO;
import org.ironsight.wpplugin.macromachine.operations.ValueProviders.IPositionValueGetter;
import org.ironsight.wpplugin.macromachine.i18n.Fonts;
import org.ironsight.wpplugin.macromachine.operations.ValueProviders.IPositionValueSetter;
import org.ironsight.wpplugin.macromachine.operations.ValueProviders.InputOutputProvider;

public class LayerMappingTopPanel extends LayerMappingPanel
{
    private static final String defaultFont = "Segoe UI Emoji";
    public static final Font header1Font = Fonts.of(defaultFont, Font.PLAIN, 14);
    public static final Font header2Font = Fonts.of(defaultFont, Font.PLAIN, 14);
    public static final Font macroFont = Fonts.of(defaultFont, Font.PLAIN, 14);
    public static final Font actionFont = Fonts.of(defaultFont, Font.PLAIN, 14);
    public static final Font ioFont = Fonts.of(defaultFont, Font.PLAIN, 14);

    boolean isInit;
    private JTextField description;
    private JTextField nameField;
    private ActionTypeComboBox actionTypeComboBox;
    private IoSelectLabel outputSelect;
    private IoSelectLabel inputSelect;

    public LayerMappingTopPanel() {
        super();
        initialize();
    }

    @Override
    protected void updateComponents() {
        actionTypeComboBox.setTo(mapping.getActionType());
        outputSelect.SetSelected(mapping.output);
        inputSelect.SetSelected(mapping.input);
        description.setText(mapping.getDescription());
        nameField.setText(mapping.getName());
        this.repaint();
    }

    private void updateFromInputs() {
        if (!isInit && isAllowEvents() && mapping != null) {
            MappingAction newMap = mapping.withName(nameField.getText())
                    .withDescription(description.getText())
                    .withType(actionTypeComboBox.getSelectedProvider());
            if (!inputSelect.getSelectedProvider().getName().equals(mapping.input.getName())) // rebuild map
                newMap = newMap.withInput((IPositionValueGetter) inputSelect.getSelectedProvider())
                        .withNewPoints(mapping.getMappingPoints());
            if (!outputSelect.getSelectedProvider().getName().equals(mapping.output.getName())) { // rebuild map
                MappingPoint[] mps = mapping.getMappingPoints();
                IPositionValueSetter output = (IPositionValueSetter) outputSelect.getSelectedProvider();
                if (output.getProviderType() == ProviderType.INTERMEDIATE_SELECTION) // special case: for filters, all
                    // mapping points map to PASS by
                    // default
                    mps = Arrays.stream(mps)
                            .map(mp -> new MappingPoint(mp.input, ActionFilterIO.PASS_VALUE))
                            .toArray(MappingPoint[]::new);
                newMap = newMap.withOutput(output).withNewPoints(mps);
            }

            updateMapping(newMap);
        }
    }

    @Override
    protected void initComponents() {
        isInit = true;
        this.setLayout(new BorderLayout());

        JPanel textInputs = new JPanel(new BorderLayout());
        this.add(textInputs, BorderLayout.NORTH);

        nameField = new JTextField();
        nameField.setBorder(BorderFactory.createTitledBorder(tr("macro.action.name")));

        nameField.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                super.focusLost(e);
                if (isAllowEvents())
                    SwingUtilities.invokeLater(() -> updateFromInputs());
            }
        });

        nameField.setFont(header1Font);
        textInputs.add(nameField, BorderLayout.WEST);

        description = new JTextField();
        description.setBorder(BorderFactory.createTitledBorder(tr("macro.description.label")));

        description.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                super.focusLost(e);
                if (isAllowEvents())
                    SwingUtilities.invokeLater(() -> updateFromInputs());
            }
        });
        description.setFont(header2Font);
        textInputs.add(description, BorderLayout.CENTER);

        JPanel comboboxes = new JPanel(new GridLayout(0, 3));
        this.add(comboboxes, BorderLayout.CENTER);
        inputSelect = new IoSelectLabel(selected -> {
            if (isAllowEvents())
                this.updateFromInputs();
        }, InputOutputProvider.INSTANCE.asInputProvider());
        inputSelect.setBorder(BorderFactory.createTitledBorder(tr("macro.action.input")));
        inputSelect.setFont(header2Font);
        comboboxes.add(inputSelect);

        actionTypeComboBox = new ActionTypeComboBox();
        actionTypeComboBox.setBorder(BorderFactory.createTitledBorder(tr("macro.action.type")));
        actionTypeComboBox.setFont(header2Font);
        comboboxes.add(actionTypeComboBox);
        actionTypeComboBox.addActionListener(e -> {
            if (isAllowEvents())
                SwingUtilities.invokeLater(this::updateFromInputs);
        });

        outputSelect = new IoSelectLabel(selected -> {
            if (isAllowEvents())
                this.updateFromInputs();
        }, InputOutputProvider.INSTANCE.asOutputProvider());
        outputSelect.setBorder(BorderFactory.createTitledBorder(tr("macro.action.output")));
        comboboxes.add(outputSelect);
        outputSelect.setFont(header2Font);
        isInit = false;
    }
}

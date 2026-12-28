package org.ironsight.wpplugin.macromachine.i18n;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Container;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import org.ironsight.wpplugin.macromachine.Gui.Dialogs;
import org.ironsight.wpplugin.macromachine.Gui.OverlayStyle;
import org.ironsight.wpplugin.macromachine.Layers.CityBuilder.CityEditToolOperation;
import org.ironsight.wpplugin.macromachine.Layers.HeightBrush.HeightBrush;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.NumericInput;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.PathTool;
import org.ironsight.wpplugin.macromachine.Layers.WaterBrush.WaterBrush;
import org.ironsight.wpplugin.macromachine.operations.PreviewOperation;
import org.junit.jupiter.api.Test;
import org.pepsoft.worldpainter.operations.Operation;

/** Runs with German texts, in its own JVM (see surefire in pom.xml). */
class ToolsGermanCheck
{
    @Test
    void numbersAreGerman() {
        assertEquals("Detail: 15,0 Pixel pro Block", Texts.number(Texts.tr("brush.detail.one"), 15.0));
        assertEquals("51 %", Texts.tr("common.percent", 51));
        var typed = new NumericInput();
        typed.handleKey(0, '1', false);
        typed.handleKey(0, ',', false);
        typed.handleKey(0, '5', false);
        assertEquals("1,5|", typed.display("0"));
        assertEquals(1.5, typed.apply(0));
    }

    /** Swing's own fields take "4,5" for 45 in WorldPainter. */
    @Test
    void numberFieldsReadPointAndComma() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var spinner = OverlayStyle.spinner(new JSpinner(new SpinnerNumberModel(1d, 0d, 100d, .25d)));
            var field = ((JSpinner.DefaultEditor) spinner.getEditor()).getTextField();
            for (String typed : List.of("4,5", "4.5")) {
                spinner.setValue(1d);
                field.setText(typed);
                assertDoesNotThrow(spinner::commitEdit);
                assertEquals(4.5, spinner.getValue());
                assertEquals("4,5", field.getText());
            }
            field.setText("1000");
            assertThrows(ParseException.class, spinner::commitEdit, "above the maximum");
        });
    }

    @Test
    void swingsFileChooserIsGermanOnlyInOurWindows() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Object before = UIManager.get("FileChooser.cancelButtonText");
            var chooser = Dialogs.fileChooser();
            assertTrue(texts(chooser).containsAll(List.of("Abbrechen", "Dateiname:")));
            assertEquals("Alle Dateien", chooser.getFileFilter().getDescription());
            chooser.setAcceptAllFileFilterUsed(false);
            assertEquals(0, chooser.getChoosableFileFilters().length);
            assertEquals(before, UIManager.get("FileChooser.cancelButtonText"));
        });
    }

    private static List<String> texts(Container container) {
        var texts = new ArrayList<String>();
        for (var child : container.getComponents()) {
            if (child instanceof AbstractButton button)
                texts.add(button.getText());
            if (child instanceof JLabel label)
                texts.add(label.getText());
            if (child instanceof Container inner)
                texts.addAll(texts(inner));
        }
        return texts;
    }

    @Test
    void translatedToolsKeepTheirIcons() throws Exception {
        assertEquals(Locale.GERMAN, Texts.language());
        SwingUtilities.invokeAndWait(() -> {
            List<Operation> tools = List.of(new HeightBrush(), new WaterBrush(), new PathTool(),
                    new CityEditToolOperation(), new PreviewOperation());
            assertEquals(List.of("Höhenpinsel", "Wasserpinsel", "Pfadwerkzeug", "Stadtwerkzeug", "3D-Vorschau"),
                    tools.stream().map(Operation::getName).toList());
            for (Operation tool : tools)
                assertNotNull(tool.getIcon(), tool.getName());
        });
    }
}

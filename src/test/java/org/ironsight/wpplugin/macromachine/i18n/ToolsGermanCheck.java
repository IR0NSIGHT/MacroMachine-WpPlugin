package org.ironsight.wpplugin.macromachine.i18n;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.List;
import java.util.Locale;
import javax.swing.SwingUtilities;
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

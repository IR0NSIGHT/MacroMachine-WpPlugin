package org.ironsight.wpplugin.macromachine.Gui;

import static org.ironsight.wpplugin.macromachine.i18n.Texts.tr;

import java.awt.Frame;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.ironsight.wpplugin.macromachine.Gui.HelpDialog.HelpItem;
import org.ironsight.wpplugin.macromachine.i18n.Texts;

/**
 * The tools' help dialogs, opened from their menus and screenshotted in
 * isolation (city / road / water / height / 3d). Refers to no tool class, so
 * the screenshots run with a minimal classpath.
 * <p>
 * The texts of a tool are {@code <tool>.name}, {@code <tool>.help} and the rows
 * {@code <tool>.help.01.input} / {@code .effect}, {@code 02}, ...
 */
public enum HelpCatalog {
    CITY("city-tool", "cityTool"), ROAD("path-tool", "pathTool"), WATER("water-brush", "waterBrush"), HEIGHT(
            "height-brush", "heightBrush"), THREE_D("3d-preview", "preview", RendererKeyBindingsPanel::getHelpItems);

    private final String fileName;
    private final String tool;
    private final Supplier<List<HelpItem>> itemsSupplier;

    HelpCatalog(String fileName, String tool) {
        this(fileName, tool, () -> items(tool));
    }

    HelpCatalog(String fileName, String tool, Supplier<List<HelpItem>> itemsSupplier) {
        this.fileName = fileName;
        this.tool = tool;
        this.itemsSupplier = itemsSupplier;
    }

    private static List<HelpItem> items(String tool) {
        var items = new ArrayList<HelpItem>();
        for (int row = 1; Texts.has(key(tool, row) + ".input"); row++)
            items.add(new HelpItem(tr(key(tool, row) + ".input"), tr(key(tool, row) + ".effect")));
        return items;
    }

    private static String key(String tool, int row) {
        return String.format("%s.help.%02d", tool, row);
    }

    public String getFileName() {
        return fileName + ".png";
    }

    public HelpDialog createDialog(Frame owner) {
        return new HelpDialog(owner, getTitle(), tr(tool + ".help"), itemsSupplier.get());
    }

    public List<HelpItem> getHelpItems() {
        return itemsSupplier.get();
    }

    public String getTitle() {
        return tr(tool + ".name");
    }
}

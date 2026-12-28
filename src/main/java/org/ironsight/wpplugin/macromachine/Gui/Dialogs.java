package org.ironsight.wpplugin.macromachine.Gui;

import static org.ironsight.wpplugin.macromachine.i18n.Texts.tr;

import java.awt.Component;
import java.io.File;
import java.util.HashMap;
import java.util.Map;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.UIManager;
import javax.swing.filechooser.FileFilter;

/**
 * Swing's own dialogs in the plugin's language: WorldPainter keeps the JVM
 * English, and Java has texts for a few languages only.
 */
public final class Dialogs
{
    /** Swing's keys and ours. */
    private static final Map<String, String> FILE_CHOOSER = Map.ofEntries(
            Map.entry("lookInLabelText", "fileChooser.lookIn"), Map.entry("fileNameLabelText", "fileChooser.fileName"),
            Map.entry("folderNameLabelText", "fileChooser.folderName"),
            Map.entry("filesOfTypeLabelText", "fileChooser.filesOfType"),
            Map.entry("upFolderToolTipText", "fileChooser.up"), Map.entry("homeFolderToolTipText", "fileChooser.home"),
            Map.entry("newFolderToolTipText", "fileChooser.newFolder"),
            Map.entry("newFolderActionLabelText", "fileChooser.newFolder"),
            Map.entry("listViewButtonToolTipText", "fileChooser.list"),
            Map.entry("listViewActionLabelText", "fileChooser.list"),
            Map.entry("detailsViewButtonToolTipText", "fileChooser.details"),
            Map.entry("detailsViewActionLabelText", "fileChooser.details"),
            Map.entry("viewMenuButtonToolTipText", "fileChooser.view"),
            Map.entry("viewMenuLabelText", "fileChooser.view"),
            Map.entry("refreshActionLabelText", "fileChooser.refresh"), Map.entry("openButtonText", "fileChooser.open"),
            Map.entry("openButtonToolTipText", "fileChooser.open"),
            Map.entry("directoryOpenButtonText", "fileChooser.open"),
            Map.entry("directoryOpenButtonToolTipText", "fileChooser.open"),
            Map.entry("cancelButtonText", "common.cancel"), Map.entry("cancelButtonToolTipText", "common.cancel"),
            Map.entry("fileNameHeaderText", "fileChooser.header.name"),
            Map.entry("fileSizeHeaderText", "fileChooser.header.size"),
            Map.entry("fileTypeHeaderText", "fileChooser.header.type"),
            Map.entry("fileDateHeaderText", "fileChooser.header.date"));

    private Dialogs() {
    }

    /**
     * @param type
     *            of {@link JOptionPane}
     */
    public static void message(Component owner, Object message, String title, int type) {
        String ok = tr("common.ok");
        JOptionPane.showOptionDialog(owner, message, title, JOptionPane.DEFAULT_OPTION, type, null, new Object[]{ok},
                ok);
    }

    /** What the user typed, or null if they cancelled. */
    public static String input(Component owner, String prompt, String title) {
        String ok = tr("common.ok"), cancel = tr("common.cancel");
        var pane = new JOptionPane(prompt, JOptionPane.PLAIN_MESSAGE, JOptionPane.OK_CANCEL_OPTION, null,
                new Object[]{ok, cancel}, ok);
        pane.setWantsInput(true);
        var dialog = pane.createDialog(owner, title);
        pane.selectInitialValue();
        dialog.setVisible(true);
        dialog.dispose();
        return typed(pane, cancel);
    }

    /** Closing the window leaves no value. */
    static String typed(JOptionPane pane, String cancel) {
        return pane.getValue() == null || cancel.equals(pane.getValue()) ? null : pane.getInputValue().toString();
    }

    /** It reads its texts while it is made: WorldPainter's own stay as they are. */
    public static JFileChooser fileChooser() {
        var before = new HashMap<String, Object>();
        FILE_CHOOSER.forEach((swing, ours) -> {
            String key = "FileChooser." + swing;
            before.put(key, UIManager.put(key, tr(ours)));
        });
        try {
            return new JFileChooser() {
                private FileFilter allFiles; // asked for while the constructor runs

                /** Swing's own reads its name whenever it is shown. */
                @Override
                public FileFilter getAcceptAllFileFilter() {
                    if (allFiles == null)
                        allFiles = new FileFilter() {
                            @Override
                            public boolean accept(File file) {
                                return true;
                            }

                            @Override
                            public String getDescription() {
                                return tr("fileChooser.allFiles");
                            }
                        };
                    return allFiles;
                }
            };
        } finally {
            before.forEach(UIManager::put);
        }
    }
}

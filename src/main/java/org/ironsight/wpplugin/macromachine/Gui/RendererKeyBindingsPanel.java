package org.ironsight.wpplugin.macromachine.Gui;

import static org.ironsight.wpplugin.macromachine.i18n.Texts.tr;

import java.awt.BorderLayout;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JEditorPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import org.ironsight.wpplugin.macromachine.Gui.HelpDialog.HelpItem;
import org.ironsight.wpplugin.macromachine.i18n.Texts;

public class RendererKeyBindingsPanel extends JPanel
{
    public static List<HelpItem> getHelpItems() {
        try {
            List<Binding> bindings = loadBindings();
            if (bindings.isEmpty()) {
                return List.of(new HelpItem("", tr("preview.key.none")));
            }
            List<HelpItem> items = new ArrayList<>(bindings.size());
            for (Binding b : bindings) {
                String effect = b.description != null && !b.description.isBlank()
                        ? b.description
                        : actionName(b.enumName);
                items.add(new HelpItem(keyName(b.keyName), effect));
            }
            return List.copyOf(items);
        } catch (ClassNotFoundException e) {
            return List.of(new HelpItem("", tr("preview.key.missing")));
        } catch (Exception e) {
            return List.of(new HelpItem("", tr("preview.key.failed", e.getMessage())));
        }
    }

    public RendererKeyBindingsPanel() {
        super(new BorderLayout());

        String html = buildHtml();
        JEditorPane editorPane = new JEditorPane();
        editorPane.setContentType("text/html");
        editorPane.setEditable(false);
        editorPane.setText(html);

        JScrollPane scrollPane = new JScrollPane(editorPane);
        this.add(scrollPane, BorderLayout.CENTER);
    }

    private String buildHtml() {
        StringBuilder sb = new StringBuilder();
        sb.append("<html><head><style>")
                .append("body { font-family: sans-serif; padding: 12px; }")
                .append("table { border-collapse: collapse; width: 100%; }")
                .append("th, td { border: 1px solid #ccc; padding: 6px 10px; text-align: left; }")
                .append("th { background-color: #f0f0f0; }")
                .append("</style></head><body>");
        sb.append("<h2>").append(tr("preview.key.title")).append("</h2>");
        sb.append("<table><tr><th>")
                .append(tr("preview.key.action"))
                .append("</th><th>")
                .append(tr("preview.key.key"))
                .append("</th></tr>");

        try {
            List<Binding> bindings = loadBindings();
            if (bindings.isEmpty()) {
                sb.append(messageRow(tr("preview.key.none")));
            } else {
                for (Binding b : bindings) {
                    String actionLabel = actionName(b.enumName);
                    sb.append("<tr><td>")
                            .append(escapeHtml(actionLabel))
                            .append("</td><td>")
                            .append(escapeHtml(keyName(b.keyName)))
                            .append("</td></tr>");
                }
            }
        } catch (ClassNotFoundException e) {
            sb.append(messageRow(tr("preview.key.missing")));
        } catch (Exception e) {
            sb.append(messageRow(tr("preview.key.failed", e.getMessage())));
        }

        sb.append("</table></body></html>");
        return sb.toString();
    }

    private static String messageRow(String message) {
        return "<tr><td colspan='2'>" + escapeHtml(message) + "</td></tr>";
    }

    /**
     * CubeArray names its actions in code only; ones we do not know stay English.
     */
    private static String actionName(String enumName) {
        String position = "CAM_FIX_POS_";
        if (enumName.startsWith(position))
            return tr("preview.key.CAM_FIX_POS", enumName.substring(position.length()));
        String key = "preview.key." + enumName;
        return Texts.has(key) ? tr(key) : formatEnumName(enumName);
    }

    /** "Left Ctrl", "Numpad 3", "Q". */
    private static String keyName(String name) {
        String numpad = "Numpad ";
        if (name.startsWith(numpad))
            return tr("preview.input.Numpad", name.substring(numpad.length()));
        String key = "preview.input." + name.replace(' ', '_');
        return Texts.has(key) ? tr(key) : name;
    }

    private static String formatEnumName(String enumName) {
        String spaced = enumName.replace('_', ' ').toLowerCase();
        return spaced.substring(0, 1).toUpperCase() + spaced.substring(1);
    }

    private static String escapeHtml(String text) {
        if (text == null)
            return "";
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private record Binding(String enumName, String keyName, String description) {
    }

    private static List<Binding> loadBindings() throws ClassNotFoundException, ReflectiveOperationException {
        Class<?> keyBindingClass = Class.forName("org.ironsight.cubearray.render.KeyBinding");
        Object[] values = (Object[]) keyBindingClass.getMethod("values").invoke(null);
        Field keyNameField = keyBindingClass.getField("keyName");
        Field descriptionField;
        try {
            descriptionField = keyBindingClass.getField("description");
        } catch (NoSuchFieldException e) {
            descriptionField = null;
        }
        List<Binding> result = new ArrayList<>(values.length);
        for (Object kb : values) {
            String enumName = ((Enum<?>) kb).name();
            String keyName = (String) keyNameField.get(kb);
            String description = null;
            if (descriptionField != null) {
                Object d = descriptionField.get(kb);
                if (d instanceof String s)
                    description = s;
            }
            result.add(new Binding(enumName, keyName, description));
        }
        return result;
    }
}

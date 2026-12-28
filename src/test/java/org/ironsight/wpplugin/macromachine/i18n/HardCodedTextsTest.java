package org.ironsight.wpplugin.macromachine.i18n;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Finds text that the user interface shows without going through {@link Texts}.
 * It knows the usual Swing calls, not text that reaches them through variables.
 */
class HardCodedTextsTest
{
    private static final Path SOURCES = Path.of("src/main/java/org/ironsight/wpplugin/macromachine");
    private static final Pattern COMMENT = Pattern.compile("(?s)/\\*.*?\\*/|(?m)^\\s*//.*$");
    private static final Pattern SHOWN = Pattern.compile("(?:\\.(?:setText|setToolTipText|setTitle|setDialogTitle|"
            + "addTab|drawString|createTitledBorder)|new (?:JLabel|JButton|JToggleButton|JMenu|JMenuItem|JCheckBox|"
            + "JCheckBoxMenuItem|JRadioButton|JRadioButtonMenuItem|JFrame|TitledBorder)|ErrorPopUpString|logMessage)"
            + "\\(\\s*\"([^\"]*\\p{L}{2}[^\"]*)\"");
    private static final Pattern SWINGS_OWN = Pattern
            .compile("JOptionPane\\.show(?:Message|Input|Confirm)Dialog|new JFileChooser\\(");
    /**
     * Windows that only a developer's main method opens, and a renderer's stand-in.
     */
    private static final Set<String> NOT_SHOWN = Set.of("HELLO WORLD", "NULL", "Main Window", "HelpDialog Example",
            "Help", "Select Layer Mapping", "This is the content of Tab 3", "Path Tool Options",
            "Emoji Button Example");

    @Test
    void theUserInterfaceShowsOnlyTranslatedTexts() throws IOException {
        var found = new TreeSet<String>();
        try (var files = Files.walk(SOURCES)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                String code = COMMENT.matcher(Files.readString(file)).replaceAll("");
                SHOWN.matcher(code)
                        .results()
                        .map(match -> match.group(1))
                        // tags and icons are not text
                        .filter(text -> Pattern.compile("\\p{L}{2}")
                                .matcher(text.replaceAll("<[^>]*>?|\\\\u[\\p{XDigit}]{4}", ""))
                                .find())
                        .filter(text -> !NOT_SHOWN.contains(text))
                        .forEach(text -> found.add(file.getFileName() + ": " + text));
                if (!file.endsWith("Gui/Dialogs.java"))
                    SWINGS_OWN.matcher(code)
                            .results()
                            .forEach(match -> found.add(file.getFileName() + ": use Dialogs, not " + match.group()));
            }
        }
        assertEquals(Set.of(), found);
    }
}

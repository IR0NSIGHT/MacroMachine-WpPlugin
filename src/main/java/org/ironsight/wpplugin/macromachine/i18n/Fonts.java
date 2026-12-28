package org.ironsight.wpplugin.macromachine.i18n;

import java.awt.Font;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.swing.UIManager;
import javax.swing.plaf.FontUIResource;
import javax.swing.text.StyleContext;

/**
 * Fonts that have the letters of the texts' language: most lack Chinese,
 * Japanese, Korean or Hindi ones, and Java only looks for them in other fonts
 * where it is asked to.
 */
public final class Fonts
{
    /**
     * Windows' own font for a language. Java would take old pixel fonts for the
     * first three, and none for Hindi.
     */
    private static final Map<String, String> FAMILIES = Map.of("zh", "Microsoft YaHei UI", "ja", "Yu Gothic UI", "ko",
            "Malgun Gothic", "hi", "Nirmala UI");

    private Fonts() {
    }

    /** The family if it can show the texts, else one that can. */
    public static Font of(String family, int style, int size) {
        return showing(Texts.tr("heightBrush.description"), Texts.language(), family, style, size);
    }

    /** The family if it can show the text, else one that can. */
    public static Font showing(String text, Locale language, String family, int style, int size) {
        String own = FAMILIES.getOrDefault(language.getLanguage(), family);
        for (Font font : List.of(new Font(family, style, size), withSubstitutes(own, style, size)))
            if (font.canDisplayUpTo(text) < 0)
                return font;
        return new Font(Font.DIALOG, style, size);
    }

    /** The family, with other fonts for the letters it lacks. */
    private static Font withSubstitutes(String family, int style, int size) {
        return StyleContext.getDefaultStyleContext().getFont(family, style, size);
    }

    /**
     * Tooltips, messages and plain dialogs take their font from WorldPainter's look
     * and feel. Where that one cannot show the language, all of WorldPainter gets
     * one that can: it creates these windows, not we.
     */
    public static void install() {
        var defaults = UIManager.getLookAndFeelDefaults();
        for (Object key : List.copyOf(defaults.keySet()))
            if (key.toString().endsWith("ont") && defaults.getFont(key) instanceof Font font
                    && font.canDisplayUpTo(Texts.tr("heightBrush.description")) >= 0)
                UIManager.put(key, new FontUIResource(of(font.getFamily(), font.getStyle(), font.getSize())));
    }
}

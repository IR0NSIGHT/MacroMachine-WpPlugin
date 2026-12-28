package org.ironsight.wpplugin.macromachine.i18n;

import java.text.DecimalFormatSymbols;
import java.text.MessageFormat;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.prefs.Preferences;

/**
 * The plugin's texts in the user's language: English in
 * {@code i18n/texts.properties}, other languages beside it. WorldPainter forces
 * the JVM's default locale to English, so the language comes from the user's
 * choice or the operating system instead. It is fixed when the plugin starts:
 * WorldPainter reads the tools' names only once.
 */
public final class Texts
{
    /** What the user can choose; a new language needs an entry here. */
    public enum Language {
        /** The operating system's language, or English if there are no texts for it. */
        AUTO(null, null), ENGLISH("en", "English"), GERMAN("de", "Deutsch"), SPANISH("es", "Español"), FRENCH("fr",
                "Français"), PORTUGUESE("pt", "Português (Brasil)"), ITALIAN("it", "Italiano"), POLISH("pl",
                        "Polski"), RUSSIAN("ru", "Русский"), CHINESE("zh",
                                "简体中文"), JAPANESE("ja", "日本語"), KOREAN("ko", "한국어"), HINDI("hi", "हिन्दी"),
        /** With the digits of the keyboard and of WorldPainter. */
        ARABIC("ar-u-nu-latn", "العربية");

        final Locale locale;
        private final String title;

        Language(String code, String title) {
            this.locale = code == null ? null : Locale.forLanguageTag(code);
            this.title = title;
        }

        /** Null for {@link #AUTO}. */
        public Locale locale() {
            return locale;
        }

        /** Its own name, the same in every language. */
        public String title() {
            return this == AUTO ? tr("settings.language.AUTO") : title;
        }
    }

    private static final String BUNDLE = "i18n.texts", CHOICE = "language";
    private static final Preferences PREFERENCES = Preferences.userRoot().node("irn_MacroMachine");
    private static final Locale LANGUAGE = resolve(System.getProperty("macromachine.language"), choice(),
            System.getProperty("user.language"));
    private static final ResourceBundle TEXTS = bundle(LANGUAGE);

    private Texts() {
    }

    /**
     * @param override
     *            a language code that wins over the choice (tests, demos), or null
     */
    static Locale resolve(String override, Language choice, String system) {
        if (override == null && choice.locale != null)
            return choice.locale;
        String code = override == null ? system : override;
        for (Language language : Language.values())
            if (language.locale != null && language.locale.getLanguage().equals(code))
                return language.locale;
        return Language.ENGLISH.locale;
    }

    static ResourceBundle bundle(Locale language) {
        // without the fallback to the JVM's locale: English must not become German
        return ResourceBundle.getBundle(BUNDLE, language, Texts.class.getClassLoader(),
                ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
    }

    /** The language of the texts, until WorldPainter closes. */
    public static Locale language() {
        return LANGUAGE;
    }

    /** What the user chose, from the next start on. */
    public static Language choice() {
        try {
            return Language.valueOf(PREFERENCES.get(CHOICE, Language.AUTO.name()));
        } catch (IllegalArgumentException unknown) {
            return Language.AUTO; // chosen in a version with more languages
        }
    }

    public static void choose(Language language) {
        PREFERENCES.put(CHOICE, language.name());
    }

    public static boolean has(String key) {
        return TEXTS.containsKey(key);
    }

    /** The text as it is, apostrophes and braces included. */
    public static String tr(String key) {
        return TEXTS.getString(key);
    }

    /**
     * The text as a {@link MessageFormat}: {@code {0}} shows the argument without
     * grouping digits, {@code {0,choice,...}} picks a plural.
     */
    public static String tr(String key, Object... arguments) {
        return format(tr(key), LANGUAGE, arguments);
    }

    /** Like {@link String#format}, with the decimal separator of the language. */
    public static String number(String pattern, Object... arguments) {
        return String.format(LANGUAGE, pattern, arguments);
    }

    public static char decimalSeparator() {
        return DecimalFormatSymbols.getInstance(LANGUAGE).getDecimalSeparator();
    }

    static String format(String pattern, Locale language, Object... arguments) {
        Object[] shown = arguments.clone();
        for (int i = 0; i < shown.length; i++)
            if (!pattern.contains("{" + i + ","))
                shown[i] = String.valueOf(shown[i]);
        return new MessageFormat(pattern, language).format(shown);
    }
}

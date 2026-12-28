package org.ironsight.wpplugin.macromachine.i18n;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Font;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

class TextsTest
{
    private static final Pattern ARGUMENT = Pattern.compile("\\{(\\d+)");
    private static final Pattern PRINTF = Pattern.compile("%[\\d.]*[a-z]"),
            TAG = Pattern.compile("</?(?:html|body|div|p|br|b|ul|li)\\b[^>]*>");
    /** All but English, which every other is compared with. */
    private static final List<Locale> TRANSLATED = Stream.of(Texts.Language.values())
            .map(language -> language.locale)
            .filter(locale -> locale != null && !locale.equals(Locale.ENGLISH))
            .toList();

    @Test
    void everyLanguageHasEveryTextWithTheSameArguments() {
        var english = Texts.bundle(Locale.ENGLISH);
        for (Locale language : TRANSLATED) {
            // a bundle falls back to English for missing keys: compare the files
            assertEquals(keys("texts"), keys("texts_" + language.getLanguage()), language.toString());
            var texts = Texts.bundle(language);
            for (String key : english.keySet()) {
                String text = texts.getString(key);
                assertEquals(arguments(english.getString(key)), arguments(text), language + " " + key);
                assertEquals(matches(PRINTF, english.getString(key)), matches(PRINTF, text), language + " " + key);
                assertEquals(matches(TAG, english.getString(key)), matches(TAG, text), language + " " + key);
            }
        }
    }

    /**
     * {@link Fonts} names fonts that come with Windows; the CI's Linux has none for
     * Chinese or Hindi.
     */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void everyLanguageHasAFont() {
        for (Locale language : TRANSLATED) {
            var texts = Texts.bundle(language);
            Font font = Fonts.showing(texts.getString("heightBrush.description"), language, "Segoe UI", Font.PLAIN, 12);
            for (String key : texts.keySet()) {
                String text = texts.getString(key).replace("\n", "");
                int missing = font.canDisplayUpTo(text);
                assertEquals(-1, missing, () -> language + " " + key + ": " + text.substring(missing));
            }
        }
    }

    @Test
    void everyTextTheCodeNamesExists() throws IOException {
        String sections = keys("texts").stream()
                .map(key -> key.substring(0, key.indexOf('.')))
                .distinct()
                .collect(Collectors.joining("|"));
        // ones that end with a dot go on at runtime
        var named = Pattern.compile("\"((?:" + sections + ")\\.[\\w.]*\\w)\"");
        var missing = new TreeSet<String>();
        try (var files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                var match = named.matcher(Files.readString(file));
                while (match.find())
                    if (!Texts.has(match.group(1)))
                        missing.add(match.group(1));
            }
        }
        assertEquals(Set.of(), missing);
    }

    @Test
    void toolNamesDifferInEveryLanguage() {
        // WorldPainter keeps the tools by name
        var tools = List.of("heightBrush.name", "waterBrush.name", "pathTool.name", "cityTool.name", "preview.name",
                "macro.name");
        for (Locale language : TRANSLATED) {
            var names = tools.stream().map(Texts.bundle(language)::getString).collect(Collectors.toSet());
            assertEquals(tools.size(), names.size(), language + ": " + names);
        }
    }

    @Test
    void theChoiceWinsOverTheOperatingSystem() {
        assertEquals(Locale.GERMAN, Texts.resolve(null, Texts.Language.AUTO, "de"));
        assertEquals(Locale.ENGLISH, Texts.resolve(null, Texts.Language.AUTO, "tlh"), "no Klingon texts");
        assertEquals(Texts.Language.ARABIC.locale, Texts.resolve(null, Texts.Language.AUTO, "ar"));
        assertEquals(Locale.ENGLISH, Texts.resolve(null, Texts.Language.ENGLISH, "de"));
        assertEquals(Locale.GERMAN, Texts.resolve(null, Texts.Language.GERMAN, "en"));
        assertEquals(Locale.ENGLISH, Texts.resolve("en", Texts.Language.GERMAN, "de"), "tests and demos");
    }

    @Test
    void englishStaysEnglishOnAGermanComputer() {
        Locale before = Locale.getDefault();
        Locale.setDefault(Locale.GERMAN);
        try {
            assertEquals("Height Brush", Texts.bundle(Locale.ENGLISH).getString("heightBrush.name"));
        } finally {
            Locale.setDefault(before);
        }
    }

    @Test
    void numbersInTextsAreNotGroupedAndPluralsFit() {
        assertEquals("Ziel 1200", Texts.format("Ziel {0}", Locale.GERMAN, 1200));
        String objects = Texts.bundle(Locale.GERMAN).getString("cityTool.selected");
        assertEquals("1 Objekt markiert", Texts.format(objects, Locale.GERMAN, 1));
        assertEquals("3 Objekte markiert", Texts.format(objects, Locale.GERMAN, 3));
    }

    /** Patterns lose their arguments silently behind a single apostrophe. */
    @Test
    void textsWithArgumentsShowThem() {
        for (Locale language : TRANSLATED) {
            var texts = Texts.bundle(language);
            for (String key : texts.keySet()) {
                var arguments = arguments(texts.getString(key));
                if (arguments.isEmpty())
                    continue;
                var values = new Object[arguments.size()];
                for (int i = 0; i < values.length; i++)
                    values[i] = 70 + i;
                String shown = Texts.format(texts.getString(key), language, values);
                for (int i = 0; i < values.length; i++)
                    if (!key.equals("cityTool.grid.hint.selected") || i > 0)
                        assertTrue(shown.contains(String.valueOf(values[i])), language + " " + key + ": " + shown);
            }
        }
    }

    private static List<String> matches(Pattern pattern, String text) {
        return pattern.matcher(text).results().map(match -> match.group()).sorted().toList();
    }

    private static Set<String> arguments(String text) {
        var arguments = new HashSet<String>();
        var match = ARGUMENT.matcher(text);
        while (match.find())
            arguments.add(match.group(1));
        return arguments;
    }

    private static Set<String> keys(String file) {
        var texts = new java.util.Properties();
        try (var reader = Files.newBufferedReader(Path.of("src/main/resources/i18n", file + ".properties"))) {
            texts.load(reader);
        } catch (IOException exception) {
            throw new java.io.UncheckedIOException(exception);
        }
        return texts.stringPropertyNames();
    }
}

package org.ironsight.wpplugin.macromachine.Demo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One line of a recorded demo, as {@code 1234 press "#HeightBrush.Merge" 0.500
 * 0.500 1}: small changes such as a renamed button are made in the file.
 *
 * @param at
 *            milliseconds since the recording began
 * @param target
 *            what the mouse is on, see {@link Targets}; empty for keys
 * @param x
 *            where on the target: blocks on the map, 0 to 1 across a control,
 *            pixels of the screen for the mouse's path
 * @param value
 *            the mouse button, the wheel's notches, or the key code
 */
record Step(long at, Action action, String target, double x, double y, int value) {
    enum Action {
        MOVE, PRESS, RELEASE, WHEEL, KEYDOWN, KEYUP;

        /** Whether the mouse has to be on its target then. */
        boolean onTarget() {
            return this == PRESS || this == RELEASE || this == WHEEL;
        }
    }

    /** The mouse's path between targets, in pixels of the screen. */
    static final String SCREEN = "screen";
    private static final Pattern LINE = Pattern
            .compile("(\\d+)\\s+(\\w+)\\s+\"(.*)\"\\s+(-?[\\d.]+)\\s+(-?[\\d.]+)\\s+(-?\\d+)");

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "%7d %-8s \"%s\" %.3f %.3f %d", at, action.name().toLowerCase(Locale.ROOT),
                target, x, y, value);
    }

    static void write(Path file, List<Step> steps) throws IOException {
        Files.write(file, steps.stream().map(Step::toString).toList());
    }

    static List<Step> read(Path file) throws IOException {
        var steps = new ArrayList<Step>();
        int number = 0;
        for (String line : Files.readAllLines(file)) {
            number++;
            if (line.isBlank() || line.startsWith("#"))
                continue;
            Matcher parts = LINE.matcher(line.strip());
            if (!parts.matches())
                throw new IOException(file + ":" + number + " is no step: " + line);
            steps.add(new Step(Long.parseLong(parts.group(1)), Action.valueOf(parts.group(2).toUpperCase(Locale.ROOT)),
                    parts.group(3), Double.parseDouble(parts.group(4)), Double.parseDouble(parts.group(5)),
                    Integer.parseInt(parts.group(6))));
        }
        return steps;
    }
}

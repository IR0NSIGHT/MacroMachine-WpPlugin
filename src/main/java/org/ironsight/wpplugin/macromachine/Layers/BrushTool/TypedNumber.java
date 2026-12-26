package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;

/**
 * A number the user can type over the map: a mode's value or the number of an
 * open operation panel.
 *
 * @param noun
 *            what it is, in the explanation ("target")
 * @param label
 *            in front of the number while it is typed ("Flatten target")
 * @param unit
 *            in front of the number everywhere ("Y " for heights), or empty
 * @param wholeNumbers
 *            whether it is rounded to whole blocks
 * @param setter
 *            takes any number and keeps it within the allowed range
 */
public record TypedNumber(String noun, String label, String unit, boolean wholeNumbers, DoubleSupplier getter,
        DoubleConsumer setter) {
    double value() {
        return getter.getAsDouble();
    }

    void set(double value) {
        setter.accept(value);
    }

    /** The number with its unit, as "Y 70.3". */
    String text(double value) {
        return unit + digits(value);
    }

    String digits(double value) {
        return BrushTool.digits(wholeNumbers ? Math.round(value) : value);
    }
}

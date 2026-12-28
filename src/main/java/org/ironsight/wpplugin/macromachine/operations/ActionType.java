package org.ironsight.wpplugin.macromachine.operations;

import static org.ironsight.wpplugin.macromachine.i18n.Texts.tr;

import org.ironsight.wpplugin.macromachine.Gui.EditActions.MappingPointValue;

/**
 * defines how a MappingAction influences its output. SET: overwrite value, dont
 * care what it was before INCREMENT: take existing value, add mapped value on
 * top DECREMENT: increment but negative MULTIPLY: see above DIVIDE: see above
 * LIMIT_TO: take existing value and mapped value, choose the lower number.
 * effecitlvy a "min" operation AT_LEAST: take existing value and mapped value,
 * choose bigger number. "max" operation
 *
 * <p>
 * note: not all action types make sense for all MappingActions, because they
 * are math operations but not all input/outputs are considered numbers by the
 * user: Colors, ActionFilter (true/false) etc.
 */
public enum ActionType {
    INCREMENT(tr("macro.type.increment")), DECREMENT(tr("macro.type.decrement")), MULTIPLY(
            tr("macro.type.multiply")), DIVIDE(tr("macro.type.divide")), SET(
                    tr("macro.type.set")), LIMIT_TO(tr("macro.type.limit")), AT_LEAST(tr("macro.type.atLeast"));

    public final String displayName;

    ActionType(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getExplanationFor(MappingPointValue mpv) {
        int numericValue = mpv.numericValue;
        String signed = (numericValue >= 0 ? "+" : "") + numericValue;
        String setterGetter = mpv.mappingValue.getName();
        return switch (this) {
            case AT_LEAST -> tr("macro.explain.atLeast", setterGetter, numericValue);
            case MULTIPLY -> tr("macro.explain.multiply", setterGetter, numericValue);
            case DIVIDE -> tr("macro.explain.divide", setterGetter, numericValue);
            case INCREMENT -> tr("macro.explain.increment", setterGetter, signed);
            case DECREMENT -> tr("macro.explain.decrement", setterGetter, signed);
            case LIMIT_TO -> tr("macro.explain.limit", setterGetter, numericValue);
            case SET -> tr("macro.explain.set", setterGetter, mpv.mappingValue.valueToString(numericValue));
        };
    }
}

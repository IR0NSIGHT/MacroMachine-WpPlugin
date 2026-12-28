package org.ironsight.wpplugin.macromachine.operations;

import static org.ironsight.wpplugin.macromachine.i18n.Texts.number;
import static org.ironsight.wpplugin.macromachine.i18n.Texts.tr;

public class ExecutionStatistic
{
    public ExecutionStatistic(MappingAction action) {
        this.action = action;
    }

    public long durationMillis;
    public long touchedTiles;
    public long touchedBlocks;
    public MappingAction action;

    @Override
    public String toString() {
        return number(tr("macro.statistic"), action.getName(), durationMillis / 1000f, touchedTiles, touchedBlocks);
    }
}

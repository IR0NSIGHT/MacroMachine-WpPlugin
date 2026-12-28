package org.ironsight.wpplugin.macromachine.operations.ValueProviders;

import static org.ironsight.wpplugin.macromachine.i18n.Texts.tr;

import java.awt.*;
import org.ironsight.wpplugin.macromachine.operations.ProviderType;
import org.pepsoft.worldpainter.Dimension;
import org.pepsoft.worldpainter.selection.SelectionBlock;
import org.pepsoft.worldpainter.selection.SelectionChunk;

public class SelectionIO extends BinaryLayerIO
{
    @Override
    public String getName() {
        return tr("io.selection");
    }

    @Override
    public String getDescription() {
        return tr("io.selection.description");
    }

    public SelectionIO() {
        super(SelectionBlock.INSTANCE, false);
    }

    @Override
    public void setValueAt(Dimension dim, int x, int y, int value) {
        dim.setBitLayerValueAt(SelectionBlock.INSTANCE, x, y, value != 0);
        if (value == 0)
            dim.setBitLayerValueAt(SelectionChunk.INSTANCE, x, y, false);
    }

    @Override
    public int getValueAt(Dimension dim, int x, int y) {
        return dim.getBitLayerValueAt(SelectionBlock.INSTANCE, x, y)
                || dim.getBitLayerValueAt(SelectionChunk.INSTANCE, x, y) ? 1 : 0;
    }

    @Override
    public boolean isVirtual() {
        return false;
    }

    @Override
    public void prepareForDimension(Dimension dim) {
        // not required
    }

    @Override
    public IMappingValue instantiateFrom(IoParameter[] data) {
        return new SelectionIO();
    }

    @Override
    public String toString() {
        return getName();
    }

    @Override
    public ProviderType getProviderType() {
        return ProviderType.SELECTION;
    }

    @Override
    public void paint(Graphics g, int value, java.awt.Dimension dim) {
        super.paint(g, value, dim);
        if (isIgnoreValue(value))
            return;
        if (value == 0) // not selected
            g.setColor(Color.LIGHT_GRAY);
        if (value == 1)
            g.setColor(Color.yellow);
        g.fillRect(0, 0, dim.width, dim.height);
    }
}

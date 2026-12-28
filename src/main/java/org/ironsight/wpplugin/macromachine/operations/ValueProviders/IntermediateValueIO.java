package org.ironsight.wpplugin.macromachine.operations.ValueProviders;

import static org.ironsight.wpplugin.macromachine.i18n.Texts.tr;

import org.ironsight.wpplugin.macromachine.operations.ProviderType;

@Deprecated // does not work anymore with iterating the map once per action
public class IntermediateValueIO extends AnnotationSetter
{

    @Override
    public String getName() {
        return tr("io.intermediate");
    }

    @Override
    public String getDescription() {
        return tr("io.intermediate.description");
    }

    @Override
    public ProviderType getProviderType() {
        return ProviderType.INTERMEDIATE;
    }

    @Override
    public IMappingValue instantiateFrom(IoParameter[] data) {
        return new IntermediateValueIO();
    }
}

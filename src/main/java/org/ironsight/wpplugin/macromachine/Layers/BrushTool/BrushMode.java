package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

/** A mode of a {@link BrushTool}, implemented by the tool's enum of modes. */
public interface BrushMode
{
    /** The mode's name in the Mode menu. */
    String title();

    String tooltip();

    /** Whether the mode pulls to the flatten target: shows the target and Auto. */
    boolean flattens();
}

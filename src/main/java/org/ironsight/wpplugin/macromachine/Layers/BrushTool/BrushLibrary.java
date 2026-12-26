package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.pepsoft.worldpainter.brushes.Brush;

/** The brushes a {@link BrushTool} can choose from. */
public interface BrushLibrary
{
    /**
     * @param folder
     *            the palette the brush is in
     */
    record Entry(Brush brush, String folder) {
    }

    /** All brushes, in the order of their palettes. */
    List<Entry> brushes();

    /** Makes a brush the current one, for the active tool too. */
    void select(Brush brush);

    /** These image files changed: brushes made from them read them again. */
    void reload(Set<Path> images);
}

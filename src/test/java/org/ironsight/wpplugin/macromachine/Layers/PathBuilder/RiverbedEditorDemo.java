package org.ironsight.wpplugin.macromachine.Layers.PathBuilder;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import javax.swing.border.EmptyBorder;
import org.ironsight.wpplugin.macromachine.Gui.DialogStyle;

/**
 * Isolated run of the riverbed editor outside WorldPainter: only its view, as
 * it looks in the Path Tool, and below it the width of the river, which the
 * path's nodes have in the Path Tool. Run its main; pass a PNG path as the
 * first argument to also save a screenshot.
 */
public class RiverbedEditorDemo
{
    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var frame = new JFrame("Riverbed editor (isolated)");
            frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            frame.setContentPane(content(new RiverbedSettings()));
            frame.pack();
            frame.setLocationRelativeTo(null);
            frame.setVisible(true);
            if (args.length > 0)
                save(frame.getRootPane(), new File(args[0]));
        });
    }

    static JPanel content(RiverbedSettings settings) {
        var width = new JSpinner(new SpinnerNumberModel(16, 2, 200, 2));
        width.addChangeListener(event -> settings.editor().setRadius((int) width.getValue() / 2f));
        settings.editor()
                .addPropertyChangeListener(RiverbedEditor.RIVER_WIDTH,
                        event -> width.setValue(Math.round((float) event.getNewValue())));
        var fixture = new JPanel(new FlowLayout(FlowLayout.LEFT));
        fixture.add(new JLabel("Fixture: river width at the node (blocks)"));
        fixture.add(width);
        var content = new JPanel(new BorderLayout());
        content.add(settings);
        content.add(fixture, BorderLayout.SOUTH);
        DialogStyle.apply(fixture);
        fixture.setOpaque(false);
        content.setOpaque(true);
        content.setBackground(DialogStyle.WINDOW);
        int padding = DialogStyle.PADDING;
        content.setBorder(new EmptyBorder(padding, padding, padding, padding));
        return content;
    }

    private static void save(java.awt.Component component, File file) {
        var image = new BufferedImage(component.getWidth(), component.getHeight(), BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        component.paint(g);
        g.dispose();
        try {
            ImageIO.write(image, "png", file);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}

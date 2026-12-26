package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import java.awt.Window;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.swing.JOptionPane;
import org.pepsoft.util.ProgressReceiver;
import org.pepsoft.util.swing.ProgressDialog;
import org.pepsoft.util.swing.ProgressTask;
import org.pepsoft.worldpainter.Configuration;
import org.slf4j.LoggerFactory;

/**
 * Tool &gt; Trim brushes: looks through the custom brushes, says what trimming
 * changes and asks, then trims behind a progress dialog.
 */
final class TrimBrushes
{
    private static final String TITLE = "Trim brushes";

    /**
     * @param trims
     *            what can be cut
     * @param failed
     *            images that cannot be read
     */
    private record Found(List<BrushTrimmer.Trim> trims, int images, int failed) {
    }

    private record Done(Set<Path> trimmed, int failed) {
    }

    /** One image's turn; false counts as failed. */
    private interface Step<T>
    {
        void run(T item) throws IOException;
    }

    private TrimBrushes() {
    }

    /**
     * The files that were changed; empty if there was nothing to do or the user
     * cancelled.
     */
    static Set<Path> run(Window owner) {
        Path config = Configuration.getConfigDir().toPath();
        Path folder = config.resolve("brushes");
        Found found = task(owner, "Looking for empty edges", progress -> find(folder, progress));
        if (found == null)
            return Set.of();
        if (found.trims.isEmpty()) {
            JOptionPane.showMessageDialog(owner,
                    found.images == 0
                            ? "There are no PNG brushes in " + folder + "."
                            : "None of your " + found.images + " custom brushes has empty edges to cut off."
                                    + failures(found.failed, "read"),
                    TITLE, JOptionPane.INFORMATION_MESSAGE);
            return Set.of();
        }
        Path backup = config.resolve("brush backups")
                .resolve(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss")));
        var options = new Object[]{"Change " + count(found.trims.size()), "Cancel"};
        int answer = JOptionPane.showOptionDialog(owner, question(found, folder, backup),
                TITLE + ": this changes your brush image files", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE,
                null, options, options[1]);
        if (answer != 0)
            return Set.of();
        var trimmed = new HashSet<Path>(); // also what was done before the user cancelled
        Done done = task(owner, "Trimming brushes", progress -> trim(found.trims, folder, backup, trimmed, progress));
        JOptionPane.showMessageDialog(owner,
                "Trimmed " + count(trimmed.size()) + (done == null ? " before you cancelled." : ".")
                        + (done == null ? "" : failures(done.failed, "changed"))
                        + (trimmed.isEmpty()
                                ? ""
                                : "\nThe originals are in " + backup + "."
                                        + "\nWorldPainter's own palette shows the new pictures after its next start."),
                TITLE, JOptionPane.INFORMATION_MESSAGE);
        return trimmed;
    }

    static String question(List<BrushTrimmer.Trim> trims, int images, int failed, Path folder, Path backup) {
        BrushTrimmer.Trim most = trims.stream()
                .max(Comparator.comparingDouble(BrushTrimmer.Trim::larger))
                .orElseThrow();
        return trims.size() + " of your " + images + " custom brushes have empty edges that can be cut off."
                + failures(failed, "read") + "\n\n" + "This changes the image files in\n" + folder + "\n"
                + "The originals are copied first, to\n" + backup + "\n\n"
                + "A trimmed brush fills its radius: with the same radius it paints larger than before.\n"
                + String.format(Locale.ROOT, "Most of all \"%s\": %.1f times as large.\n\n",
                        most.file().getFileName().toString().replaceFirst("(?i)\\.png$", ""), most.larger())
                + "The shape stays the same. WorldPainter stretches every image to a square,\n"
                + "so a brush longer than wide keeps some empty edge at its sides.";
    }

    private static String question(Found found, Path folder, Path backup) {
        return question(found.trims, found.images, found.failed, folder, backup);
    }

    private static String count(int images) {
        return images == 1 ? "1 image" : images + " images";
    }

    private static String failures(int failed, String what) {
        return failed == 0 ? "" : "\n" + count(failed) + " could not be " + what + "; WorldPainter's log says why.";
    }

    private static Found find(Path folder, ProgressReceiver progress) throws ProgressReceiver.OperationCancelled {
        List<Path> images;
        try {
            images = BrushTrimmer.images(folder);
        } catch (IOException exception) {
            LoggerFactory.getLogger(TrimBrushes.class).error("Cannot read {}", folder, exception);
            return new Found(List.of(), 0, 0);
        }
        var trims = new ArrayList<BrushTrimmer.Trim>();
        int failed = each(images, progress, image -> {
            BrushTrimmer.Trim trim = BrushTrimmer.plan(image);
            if (trim != null)
                trims.add(trim);
        });
        return new Found(trims, images.size(), failed);
    }

    private static Done trim(List<BrushTrimmer.Trim> trims, Path folder, Path backup, Set<Path> trimmed,
            ProgressReceiver progress) throws ProgressReceiver.OperationCancelled {
        int failed = each(trims, progress, trim -> {
            BrushTrimmer.apply(trim, folder, backup);
            trimmed.add(trim.file());
        });
        return new Done(trimmed, failed);
    }

    /** @return how many failed */
    private static <T> int each(List<T> items, ProgressReceiver progress, Step<T> step)
            throws ProgressReceiver.OperationCancelled {
        int failed = 0;
        for (int i = 0; i < items.size(); i++) {
            progress.setProgress((float) i / items.size()); // throws if the user cancelled
            try {
                step.run(items.get(i));
            } catch (IOException exception) {
                failed++;
                LoggerFactory.getLogger(TrimBrushes.class).error("Cannot trim {}", items.get(i), exception);
            }
        }
        return failed;
    }

    private interface Work<T>
    {
        T run(ProgressReceiver progress) throws ProgressReceiver.OperationCancelled;
    }

    /** Behind WorldPainter's progress dialog; null if the user cancelled. */
    private static <T> T task(Window owner, String name, Work<T> work) {
        return ProgressDialog.executeTask(owner, new ProgressTask<T>() {
            @Override
            public String getName() {
                return name;
            }

            @Override
            public T execute(ProgressReceiver progress) throws ProgressReceiver.OperationCancelled {
                return work.run(progress);
            }
        });
    }
}

package org.ironsight.wpplugin.macromachine.Demo;

import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Window;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.pepsoft.worldpainter.Configuration;
import org.pepsoft.worldpainter.Main;

/**
 * WorldPainter with a demo's world, to record or to replay the demo. Started by
 * {@code demos/Demo.java}, which films it and to which it talks in lines that
 * begin with DEMO. Never saves anything: the process ends without closing the
 * world.
 */
public final class DemoMain
{
    /**
     * What is filmed, in the units of the mouse. WorldPainter turns Java's scaling
     * off, so these are pixels.
     */
    private static final Rectangle FILMED = new Rectangle(400, 80, 1536, 864);

    private DemoMain() {
    }

    /**
     * @param args
     *            record or play, the file of the recording, the world, and for play
     *            the log to write
     */
    public static void main(String[] args) throws Exception {
        if (System.getProperty("org.pepsoft.worldpainter.classifier") == null)
            throw new IllegalStateException("would use your own WorldPainter settings");
        Path recording = Path.of(args[1]);
        if (!Configuration.getConfigFile().isFile())
            settings().save();
        Main.main(new String[]{new File(args[2]).getAbsolutePath()});
        Frame frame;
        try {
            frame = frame(new File(args[2]).getName().replaceFirst("\\.world$", ""));
        } catch (IllegalStateException exception) {
            System.out.println("DEMO broken " + exception.getMessage());
            Runtime.getRuntime().halt(2);
            return;
        }
        SwingUtilities.invokeAndWait(() -> place(frame));
        Thread.sleep(800); // the docked panels settle on the new size
        System.out.printf("DEMO filmed %d %d %d %d %s%n", FILMED.x, FILMED.y, FILMED.width, FILMED.height,
                frame.getGraphicsConfiguration().getDefaultTransform().getScaleX());
        if (args[0].equals("record")) {
            new Recorder(recording, () -> Runtime.getRuntime().halt(0));
            System.out.println("DEMO recording");
            return;
        }
        List<Step> steps = Step.read(recording).stream().map(Targets::translated).toList();
        System.in.read(); // the film runs
        try {
            new Player(steps, Path.of(args[3])).play();
            System.out.println("DEMO done");
            Runtime.getRuntime().halt(0);
        } catch (Exception exception) {
            System.out.println("DEMO broken " + exception.getMessage());
            Runtime.getRuntime().halt(2);
        }
    }

    /** As after a new installation, but without anything that pops up. */
    private static Configuration settings() throws Exception {
        Files.createDirectories(Configuration.getConfigDir().toPath());
        var settings = new Configuration();
        settings.setPingAllowed(false);
        settings.setCheckForUpdates(false);
        settings.setAutosaveEnabled(false);
        settings.setShowCalloutCount(0);
        settings.setDonationStatus(Configuration.DonationStatus.NO_THANK_YOU);
        settings.setShowDonationDialogAfter(Integer.MAX_VALUE);
        settings.setMerchStoreDialogDisplayed(Integer.MAX_VALUE / 2);
        settings.setMaximumBrushSize(1000);
        return settings;
    }

    /** The main window once the world is open. */
    private static Frame frame(String world) throws Exception {
        var found = new AtomicReference<Frame>();
        var popup = new AtomicReference<String>();
        long deadline = System.currentTimeMillis() + 40_000;
        while (found.get() == null) {
            if (System.currentTimeMillis() > deadline)
                throw new IllegalStateException("the world did not open: " + world);
            Thread.sleep(200);
            SwingUtilities.invokeAndWait(() -> {
                for (Frame frame : Frame.getFrames())
                    if (frame.isShowing() && frame.getTitle().contains(world) && Targets.map() != null)
                        found.set(frame);
                for (Window window : Window.getWindows())
                    if (found.get() == null && window.isShowing() && window instanceof Dialog dialog && dialog.isModal()
                            && !dialog.getClass().getSimpleName().contains("Progress"))
                        popup.set(dialog.getTitle());
            });
            if (popup.get() != null)
                throw new IllegalStateException("WorldPainter asks something: " + popup.get());
        }
        return found.get();
    }

    /**
     * Windows counts an invisible edge, for grabbing, to the size of a window: it
     * lies outside of what is filmed.
     */
    private static void place(Frame frame) {
        frame.setExtendedState(Frame.NORMAL);
        Insets edge = frame.getInsets();
        int left = Math.max(0, edge.left - 1), right = Math.max(0, edge.right - 1),
                bottom = Math.max(0, edge.bottom - 1);
        frame.setSize(new Dimension(FILMED.width + left + right, FILMED.height + bottom));
        frame.setLocation(new Point(FILMED.x - left, FILMED.y));
        frame.setAlwaysOnTop(true); // no other window may cover what is filmed and clicked
        frame.toFront();
    }
}

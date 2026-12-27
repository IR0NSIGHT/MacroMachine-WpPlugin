package org.ironsight.wpplugin.macromachine.Demo;

import java.awt.AWTEvent;
import java.awt.EventQueue;
import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.PointerInfo;
import java.awt.Toolkit;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Writes down what someone does in WorldPainter. Ctrl + Shift + F12 ends the
 * recording.
 */
final class Recorder
{
    private static final int POLL_MS = 10;

    private final Path file;
    private final Runnable ended;
    private final List<Step> steps = new ArrayList<>();
    private final long start = System.currentTimeMillis();
    private Point mouse;
    private Point mapAtPress;
    private boolean done;

    Recorder(Path file, Runnable ended) {
        this.file = file;
        this.ended = ended;
        // before everything else: a tool may keep an event for itself, or change it
        Toolkit.getDefaultToolkit().getSystemEventQueue().push(new EventQueue() {
            @Override
            protected void dispatchEvent(AWTEvent event) {
                on(event);
                super.dispatchEvent(event);
            }
        });
        var path = new Thread(this::followMouse, "Demo mouse path");
        path.setDaemon(true);
        path.start();
        // also when WorldPainter is closed instead
        Runtime.getRuntime().addShutdownHook(new Thread(this::write));
    }

    private long now() {
        return System.currentTimeMillis() - start;
    }

    private synchronized void add(Step step) {
        if (!done)
            steps.add(step);
    }

    /** Everywhere, also over windows that are not Swing's. */
    private void followMouse() {
        try {
            while (true) {
                PointerInfo pointer = MouseInfo.getPointerInfo();
                if (pointer != null && !pointer.getLocation().equals(mouse)) {
                    mouse = pointer.getLocation();
                    add(new Step(now(), Step.Action.MOVE, Step.SCREEN, mouse.x, mouse.y, 0));
                }
                Thread.sleep(POLL_MS);
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private void on(AWTEvent event) {
        if (event instanceof MouseWheelEvent wheel)
            add(Targets.step(now(), Step.Action.WHEEL, wheel.getLocationOnScreen(), wheel.getWheelRotation()));
        else if (event instanceof MouseEvent press && event.getID() == MouseEvent.MOUSE_PRESSED) {
            mapAtPress = Targets.mapOrigin();
            add(Targets.step(now(), Step.Action.PRESS, press.getLocationOnScreen(), press.getButton()));
        } else if (event instanceof MouseEvent release && event.getID() == MouseEvent.MOUSE_RELEASED)
            add(released(release));
        else if (event instanceof KeyEvent key && event.getID() != KeyEvent.KEY_TYPED)
            onKey(key);
    }

    /**
     * A dragged map follows the mouse, which is still at the same block then: only
     * the place on the screen tells how far it was dragged.
     */
    private Step released(MouseEvent release) {
        Point at = release.getLocationOnScreen();
        return Objects.equals(mapAtPress, Targets.mapOrigin())
                ? Targets.step(now(), Step.Action.RELEASE, at, release.getButton())
                : new Step(now(), Step.Action.RELEASE, Step.SCREEN, at.x, at.y, release.getButton());
    }

    private void onKey(KeyEvent key) {
        boolean down = key.getID() == KeyEvent.KEY_PRESSED;
        if (down && key.getKeyCode() == KeyEvent.VK_F12 && key.isControlDown() && key.isShiftDown()) {
            finish();
            return;
        }
        add(new Step(now(), down ? Step.Action.KEYDOWN : Step.Action.KEYUP, "", 0, 0, key.getKeyCode()));
    }

    private void finish() {
        write();
        ended.run();
    }

    private synchronized void write() {
        if (done)
            return;
        done = true;
        // the keys that end it are no part of it
        while (!steps.isEmpty()
                && (steps.getLast().action() == Step.Action.KEYDOWN || steps.getLast().action() == Step.Action.MOVE))
            steps.removeLast();
        try {
            Step.write(file, steps);
            System.out.println("Recorded " + steps.size() + " steps: " + file);
        } catch (IOException exception) {
            exception.printStackTrace();
        }
    }
}

package org.ironsight.wpplugin.macromachine.Demo;

import java.awt.AWTException;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Point;
import java.awt.Robot;
import java.awt.event.InputEvent;
import java.awt.geom.Point2D;
import java.io.IOException;
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.ironsight.wpplugin.macromachine.Gui.SettledCapture;
import org.ironsight.wpplugin.macromachine.threeDRendering.CubeArrayRenderer;

/**
 * Does the steps of a demo with the real mouse and keyboard, at the pace and on
 * the paths they were performed, smoothed and without long pauses. Where a
 * control has moved, the path is bent to it. Logs with the time of day what
 * happened, for the film.
 */
final class Player
{
    /** A demo that cannot go on. */
    static final class Broken extends Exception
    {
        Broken(int step, String why) {
            super("step " + step + ": " + why);
        }
    }

    private static final int LONGEST_PAUSE = 600, RESULT_SHOWN = 1_800;
    /**
     * Controls are looked for once nothing is busy any more: they are there or
     * missing.
     */
    private static final int CONTROL_TIMEOUT = 2_000, MAP_TIMEOUT = 15_000, PREVIEW_TIMEOUT = 60_000;
    /** How far back and ahead the path is averaged, in milliseconds. */
    private static final int SMOOTHING = 45;
    /** Shorter waits stay in the film. */
    private static final int WORTH_CUTTING = 120;

    private final List<Step> steps;
    private final Robot robot;
    private final PrintWriter log;
    private Point2D.Double mouse;
    /** From where the mouse was when it was recorded to where it is now. */
    private double shiftX, shiftY;
    private int buttons;
    private final Set<Integer> keysDown = new HashSet<>();

    Player(List<Step> steps, Path log) throws AWTException, IOException {
        this.steps = steps;
        robot = new Robot();
        this.log = new PrintWriter(Files.newBufferedWriter(log), true);
    }

    private void log(String what) {
        log.println(System.currentTimeMillis() + " " + what);
    }

    /**
     * Leaves no key or button held, however it ends: Windows would keep them down.
     */
    void play() throws Broken, InterruptedException {
        try {
            replay();
        } finally {
            keysDown.forEach(robot::keyRelease);
            for (int button = 1; button <= 3; button++)
                robot.mouseRelease(InputEvent.getMaskForButton(button));
        }
    }

    private void replay() throws Broken, InterruptedException {
        log("begin");
        var path = new ArrayList<Step>();
        long previous = steps.isEmpty() ? 0 : steps.getFirst().at();
        for (int i = 0; i < steps.size(); i++) {
            Step step = steps.get(i);
            if (step.action() == Step.Action.MOVE) {
                path.add(step);
                continue;
            }
            Point2D.Double goal = null;
            if (step.action().onTarget()) {
                if (buttons == 0)
                    awaitIdle(i);
                goal = await(i, step);
            }
            follow(path, previous, step.at(), goal);
            path.clear();
            previous = step.at();
            if (goal != null && buttons == 0)
                checkUncovered(i, step);
            log("step " + i);
            System.out.println(
                    "DEMO step " + i + " " + step.action().name().toLowerCase(Locale.ROOT) + " " + step.target());
            act(step);
        }
        awaitIdle(steps.size());
        Thread.sleep(RESULT_SHOWN);
        log("end");
    }

    private void act(Step step) {
        switch (step.action()) {
            case PRESS -> {
                buttons++;
                log("press " + step.value());
                robot.mousePress(InputEvent.getMaskForButton(step.value()));
            }
            case RELEASE -> {
                buttons = Math.max(0, buttons - 1);
                log("release " + step.value());
                robot.mouseRelease(InputEvent.getMaskForButton(step.value()));
            }
            case WHEEL -> {
                log("wheel " + step.value());
                robot.mouseWheel(step.value());
            }
            case KEYDOWN -> {
                log("keydown " + step.value());
                keysDown.add(step.value());
                robot.keyPress(step.value());
            }
            case KEYUP -> {
                log("keyup " + step.value());
                keysDown.remove(step.value());
                robot.keyRelease(step.value());
            }
            case MOVE -> throw new IllegalStateException();
        }
    }

    // ---- the mouse's path ----

    private void follow(List<Step> path, long from, long to, Point2D.Double goal) throws InterruptedException {
        long began = System.currentTimeMillis();
        long skipped = 0, before = from;
        double toShiftX = shiftX, toShiftY = shiftY;
        if (goal != null && !path.isEmpty()) {
            toShiftX = goal.x - path.getLast().x();
            toShiftY = goal.y - path.getLast().y();
        }
        double length = 0;
        for (int i = 1; i < path.size(); i++)
            length += distance(path.get(i - 1), path.get(i));
        double done = 0;
        for (int i = 0; i < path.size(); i++) {
            Step step = path.get(i);
            skipped += tooLong(step.at() - before);
            before = step.at();
            if (i > 0)
                done += distance(path.get(i - 1), step);
            double part = length == 0 ? 1 : done / length;
            Point2D.Double smooth = smooth(path, i);
            sleepUntil(began + step.at() - from - skipped);
            move(smooth.x + shiftX + part * (toShiftX - shiftX), smooth.y + shiftY + part * (toShiftY - shiftY));
        }
        skipped += tooLong(to - before);
        shiftX = toShiftX;
        shiftY = toShiftY;
        if (goal != null && (mouse == null || mouse.distance(goal) > 0.75))
            glide(goal); // nothing was recorded on the way, or the control is elsewhere now
        sleepUntil(began + to - from - skipped);
    }

    /** A held button is no pause: brushes go on working under a resting mouse. */
    private long tooLong(long pause) {
        return buttons > 0 ? 0 : Math.max(0, pause - LONGEST_PAUSE);
    }

    private static double distance(Step one, Step other) {
        return Math.hypot(one.x() - other.x(), one.y() - other.y());
    }

    /** The average of the path around a point; its two ends stay where they are. */
    private static Point2D.Double smooth(List<Step> path, int at) {
        Step middle = path.get(at);
        int reach = (int) Math.min(SMOOTHING,
                Math.min(middle.at() - path.getFirst().at(), path.getLast().at() - middle.at()));
        double x = 0, y = 0;
        int count = 0;
        for (int i = at; i >= 0 && middle.at() - path.get(i).at() <= reach; i--, count++) {
            x += path.get(i).x();
            y += path.get(i).y();
        }
        for (int i = at + 1; i < path.size() && path.get(i).at() - middle.at() <= reach; i++, count++) {
            x += path.get(i).x();
            y += path.get(i).y();
        }
        return new Point2D.Double(x / count, y / count);
    }

    private void glide(Point2D.Double goal) throws InterruptedException {
        Point2D.Double from = mouse == null ? goal : mouse;
        int parts = (int) Math.clamp(from.distance(goal) / 12, 1, 40);
        for (int i = 1; i <= parts; i++) {
            double part = (1 - Math.cos(Math.PI * i / parts)) / 2;
            move(from.x + part * (goal.x - from.x), from.y + part * (goal.y - from.y));
            Thread.sleep(10);
        }
    }

    private void move(double x, double y) {
        mouse = new Point2D.Double(x, y);
        robot.mouseMove((int) Math.round(x), (int) Math.round(y));
        log(String.format(Locale.ROOT, "move %.2f %.2f", x, y));
    }

    private static void sleepUntil(long time) throws InterruptedException {
        long left = time - System.currentTimeMillis();
        if (left > 0)
            Thread.sleep(left);
    }

    // ---- waiting ----

    private interface Check
    {
        boolean passes() throws Exception;
    }

    private void await(int step, String what, int timeout, Check check) throws Broken, InterruptedException {
        long began = System.currentTimeMillis();
        while (true) {
            try {
                if (check.passes())
                    break;
            } catch (InterruptedException exception) {
                throw exception;
            } catch (Exception exception) {
                throw new Broken(step, what + ": " + exception);
            }
            if (System.currentTimeMillis() - began > timeout)
                throw new Broken(step, what);
            Thread.sleep(20);
        }
        long now = System.currentTimeMillis();
        if (now - began > WORTH_CUTTING)
            log.println(now + " waited " + began);
    }

    /** Until WorldPainter, its map and the 3D preview have nothing left to do. */
    private void awaitIdle(int step) throws Broken, InterruptedException {
        await(step, "WorldPainter does not become idle", MAP_TIMEOUT, () -> {
            var map = new AtomicReference<Component>();
            var busy = new AtomicReference<Boolean>();
            SwingUtilities.invokeAndWait(() -> {
                map.set(Targets.map());
                busy.set(map.get() != null
                        && SwingUtilities.getWindowAncestor(map.get()).getCursor().getType() == Cursor.WAIT_CURSOR);
            });
            return !busy.get() && (map.get() == null || SettledCapture.mapIdle(map.get()));
        });
        await(step, "the 3D preview does not finish", PREVIEW_TIMEOUT, Player::previewIdle);
    }

    private static boolean previewIdle() throws ReflectiveOperationException {
        CubeArrayRenderer renderer = CubeArrayRenderer.getInstance();
        synchronized (renderer) {
            for (String name : new String[]{"pending", "active"}) {
                Field field = CubeArrayRenderer.class.getDeclaredField(name);
                field.setAccessible(true);
                if (field.get(renderer) != null)
                    return false;
            }
        }
        return true;
    }

    private Point2D.Double await(int index, Step step) throws Broken, InterruptedException {
        if (step.target().equals(Step.SCREEN))
            return null; // beside every control: where it was
        var spot = new AtomicReference<Targets.Spot>();
        try {
            await(index, "cannot find \"" + step.target() + "\"", CONTROL_TIMEOUT, () -> {
                SwingUtilities.invokeAndWait(() -> spot.set(Targets.find(step)));
                return spot.get() != null;
            });
        } catch (Broken broken) {
            var similar = new AtomicReference<String>();
            try {
                SwingUtilities.invokeAndWait(() -> similar.set(Targets.similar(step.target())));
            } catch (java.lang.reflect.InvocationTargetException exception) {
                throw broken;
            }
            throw new Broken(index, "cannot find \"" + step.target() + "\"; there are: " + similar.get());
        }
        return spot.get().onScreen();
    }

    /** Whether the mouse really is on the target, and not on a dialog above it. */
    private void checkUncovered(int index, Step step) throws Broken, InterruptedException {
        var found = new AtomicReference<String>();
        long began = System.currentTimeMillis();
        while (true) {
            try {
                SwingUtilities.invokeAndWait(() -> found.set(Targets
                        .step(0, step.action(), new Point((int) Math.round(mouse.x), (int) Math.round(mouse.y)), 0)
                        .target()));
            } catch (java.lang.reflect.InvocationTargetException exception) {
                throw new Broken(index, exception.getCause().toString());
            }
            if (step.target().equals(found.get()))
                return;
            if (System.currentTimeMillis() - began > CONTROL_TIMEOUT)
                throw new Broken(index,
                        "the mouse should be on \"" + step.target() + "\" but is on \"" + found.get() + "\"");
            Thread.sleep(20);
        }
    }
}

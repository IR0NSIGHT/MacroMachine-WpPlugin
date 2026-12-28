package org.ironsight.wpplugin.macromachine.Demo;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dialog;
import java.awt.Frame;
import java.awt.Point;
import java.awt.Window;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.stream.Collectors;
import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import org.ironsight.wpplugin.macromachine.i18n.Texts;
import org.pepsoft.worldpainter.WorldPainterView;

/**
 * What the mouse is on, as text that survives a changed layout: a control by
 * its name or what it says, the map by the place in the world. Only used on the
 * EDT.
 */
final class Targets
{
    static final String MAP = "map";

    /** A place on the screen, in the units of the mouse. */
    record Spot(Component component, Point2D.Double onScreen) {
    }

    private Targets() {
    }

    /** The innermost control at a point of the screen, or null. */
    static Component at(Point screen) {
        Component best = null;
        for (Window window : windows()) {
            var inside = new Point(screen);
            SwingUtilities.convertPointFromScreen(inside, window);
            if (!window.contains(inside))
                continue;
            Component found = under(window, inside.x, inside.y);
            // popups and dialogs are above the window that owns them
            if (found != null && (best == null || owns(SwingUtilities.getWindowAncestor(best), window)))
                best = found;
        }
        return best;
    }

    /**
     * The control that gets the mouse's events, as Java finds it: panes that do not
     * listen to the mouse let it through to what is below them.
     */
    private static Component under(Component component, int x, int y) {
        if (component instanceof Container container)
            for (Component child : container.getComponents())
                if (child.isVisible() && child.contains(x - child.getX(), y - child.getY())) {
                    Component found = under(child, x - child.getX(), y - child.getY());
                    if (found != null)
                        return found;
                }
        return component.getMouseListeners().length > 0 || component.getMouseMotionListeners().length > 0
                || component.getMouseWheelListeners().length > 0 ? component : null;
    }

    private static boolean owns(Window owner, Window window) {
        for (Window at = window.getOwner(); at != null; at = at.getOwner())
            if (at == owner)
                return true;
        return false;
    }

    private static List<Window> windows() {
        return Arrays.stream(Window.getWindows()).filter(Window::isShowing).toList();
    }

    /** A step's target and place on it for a point of the screen. */
    static Step step(long at, Step.Action action, Point screen, int value) {
        Component component = at(screen);
        if (component == null)
            return new Step(at, action, Step.SCREEN, screen.x, screen.y, value);
        var inside = new Point(screen);
        SwingUtilities.convertPointFromScreen(inside, component);
        if (component instanceof WorldPainterView view) {
            Point2D.Double world = toWorld(view, inside);
            return new Step(at, action, MAP, world.x, world.y, value);
        }
        return new Step(at, action, unique(component), (inside.x + 0.5) / component.getWidth(),
                (inside.y + 0.5) / component.getHeight(), value);
    }

    /**
     * What is there instead of a control that is missing: those with a word of it.
     */
    static String similar(String target) {
        List<String> words = Arrays.stream(target.split("[^A-Za-z]+")).filter(word -> word.length() > 3).toList();
        return shown().stream()
                .map(component -> unique(component) + (component.isEnabled() ? "" : " (disabled)"))
                .filter(name -> !name.contains(" > ") && words.stream().anyMatch(name::contains))
                .limit(15)
                .collect(Collectors.joining(" | "));
    }

    /** With a number if several controls are called the same, as "Close". */
    private static String unique(Component component) {
        String called = describe(component);
        int number = 1;
        for (Component other : shown()) {
            if (other == component)
                break;
            if (called.equals(describe(other)))
                number++;
        }
        return number == 1 ? called : called + " #" + number;
    }

    /** Where a step's target is now, or null if it is not shown. */
    static Spot find(Step step) {
        if (step.target().equals(MAP)) {
            WorldPainterView view = map();
            if (view == null)
                return null;
            Point origin = view.getLocationOnScreen();
            Point2D.Double inside = toView(view, step.x(), step.y());
            return new Spot(view, new Point2D.Double(origin.x + inside.x, origin.y + inside.y));
        }
        for (Component component : shown())
            if (component.isEnabled() && step.target().startsWith(describe(component))
                    && step.target().equals(unique(component))) {
                Point origin = component.getLocationOnScreen();
                return new Spot(component, new Point2D.Double(origin.x + step.x() * component.getWidth(),
                        origin.y + step.y() * component.getHeight()));
            }
        return null;
    }

    /** Where the map's block 0, 0 is on the screen, or null without a map. */
    static Point mapOrigin() {
        WorldPainterView view = map();
        if (view == null)
            return null;
        Point origin = view.worldToView(0, 0);
        SwingUtilities.convertPointToScreen(origin, view);
        return origin;
    }

    static WorldPainterView map() {
        for (Component component : shown())
            if (component instanceof WorldPainterView view)
                return view;
        return null;
    }

    private static List<Component> shown() {
        var all = new ArrayList<Component>();
        for (Window window : windows())
            collect(window, all);
        return all;
    }

    private static void collect(Component component, List<Component> all) {
        if (!component.isShowing())
            return;
        all.add(component);
        if (component instanceof Container container)
            for (Component child : container.getComponents())
                collect(child, all);
    }

    // ---- the map: finer than whole blocks, so handles beside a node are hit ----

    private static double pixelsPerBlock(WorldPainterView view) {
        return view.worldToView(0, 0, 1024, 1024).width / 1024.0;
    }

    private static Point2D.Double toWorld(WorldPainterView view, Point inside) {
        Point origin = view.worldToView(0, 0);
        double block = pixelsPerBlock(view);
        return new Point2D.Double((inside.x - origin.x) / block, (inside.y - origin.y) / block);
    }

    private static Point2D.Double toView(WorldPainterView view, double x, double y) {
        Point origin = view.worldToView(0, 0);
        double block = pixelsPerBlock(view);
        return new Point2D.Double(origin.x + x * block, origin.y + y * block);
    }

    // ---- names ----

    /**
     * WorldPainter's buttons of our tools have no name, only a tooltip with the
     * tool's name and description: the one of the plugin's language instead of the
     * recorded English one.
     */
    static Step translated(Step step) {
        var english = ResourceBundle.getBundle("i18n.texts", Locale.ROOT);
        for (String tool : List.of("heightBrush", "waterBrush", "pathTool", "cityTool", "preview", "macro")) {
            String name = tool + ".name", description = tool + ".description";
            String recorded = " " + plain(english.getString(name) + ": " + english.getString(description));
            if (step.target().endsWith(recorded))
                return new Step(step.at(), step.action(),
                        step.target().substring(0, step.target().length() - recorded.length() + 1)
                                + plain(Texts.tr(name) + ": " + Texts.tr(description)),
                        step.x(), step.y(), step.value());
        }
        return step;
    }

    /**
     * A control's name, else its kind and what it says or its tooltip, else its
     * place in the nearest one that has any of these.
     */
    static String describe(Component component) {
        String own = own(component);
        if (own != null)
            return own;
        Container parent = component.getParent();
        if (parent == null)
            return kind(component);
        int same = 0;
        for (Component sibling : parent.getComponents()) {
            if (sibling == component)
                break;
            if (kind(sibling).equals(kind(component)))
                same++;
        }
        return describe(parent) + " > " + kind(component) + (same == 0 ? "" : " " + (same + 1));
    }

    private static String own(Component component) {
        if (component instanceof Dialog dialog && dialog.getTitle() != null && !dialog.getTitle().isBlank())
            return "dialog " + plain(dialog.getTitle());
        if (component instanceof Frame)
            return "frame";
        String name = component.getName();
        // Swing's own names, as null.contentPane and ComboBox.arrowButton
        if (name != null && !name.isBlank() && !name.startsWith("null.") && !name.startsWith("ComboBox."))
            return "#" + plain(name);
        String says = component instanceof AbstractButton button
                ? button.getText()
                : component instanceof JLabel label ? label.getText() : null;
        if ((says == null || says.isBlank()) && component instanceof AbstractButton button)
            says = button.getToolTipText();
        else if ((says == null || says.isBlank()) && component instanceof JComponent other
                && !(other instanceof JLabel))
            says = other.getToolTipText();
        return says == null || says.isBlank() ? null : kind(component) + " " + plain(says);
    }

    private static String kind(Component component) {
        for (Class<?> type = component.getClass(); type != null; type = type.getSuperclass())
            if (type.getName().startsWith("javax.swing.J") && type.getPackageName().equals("javax.swing"))
                return type.getSimpleName();
        return component.getClass().getSimpleName().isEmpty() ? "component" : component.getClass().getSimpleName();
    }

    /** The first line without HTML, short enough to read in the file. */
    private static String plain(String text) {
        String line = text.replaceAll("(?i)<br>.*", "")
                .replaceAll("<[^>]*>", "")
                .replace('"', '\'')
                .strip()
                .replaceAll("\\s+", " ");
        return line.length() > 60 ? line.substring(0, 60) : line;
    }
}

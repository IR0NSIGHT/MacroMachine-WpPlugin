package org.ironsight.wpplugin.macromachine.Layers.BrushTool;

import java.awt.*;
import java.awt.geom.Path2D;
import java.util.List;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import javax.swing.ButtonGroup;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.JSlider;
import org.ironsight.wpplugin.macromachine.Gui.ItemPicker.GridPicker;
import org.ironsight.wpplugin.macromachine.Gui.OverlayStyle;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.PathTool;
import org.pepsoft.worldpainter.brushes.Brush;

/**
 * The brush picker: a tile shows the brush as a mountain, its strength from
 * left to right through the centre, its name and folder. With custom brushes in
 * several folders it can show one folder only.
 */
final class BrushPicker extends GridPicker
{
    /** Large enough to tell mountains apart. */
    static final int TILE_WIDTH = 225;
    private static final String ALL_FOLDERS = "All folders";
    private static final Font FOLDER_FONT = OverlayStyle.font(Font.PLAIN, 12f);

    /**
     * How high the brushes are drawn, in blocks (100% is 100 blocks), negative as
     * holes; for both brush tools.
     */
    private static volatile int peak = 50;
    /**
     * How far the brushes in the grid are turned, in degrees clockwise as
     * WorldPainter's rotation; for both brush tools.
     */
    private static volatile int rotation;
    private static final int ROTATION_STEP = 15;

    /**
     * How the picker looked when it was closed, until WorldPainter closes; for both
     * brush tools too.
     */
    private record State(String folder, String searched, int scrolled, boolean bright) {
    }

    private static State state = new State(null, "", 0, false);

    private final JSlider heightSlider = new JSlider(-200, 200, peak);
    private final JLabel heightLabel = new JLabel("Height"), heightValue = new JLabel();
    /** In steps, so that arrow keys and the handle go from one to the next. */
    private final JSlider rotationSlider = new JSlider(-180 / ROTATION_STEP, 180 / ROTATION_STEP,
            rotation / ROTATION_STEP);
    private final JLabel rotationLabel = new JLabel("Rotation"), rotationValue = new JLabel();
    private final Supplier<Brush> current;
    private final Runnable close;
    private final PathTool.DropdownButton folderButton = new PathTool.DropdownButton(ALL_FOLDERS);
    private BrushLibrary library;
    private List<BrushLibrary.Entry> entries = List.of();
    /** Only brushes of this folder; null for all. */
    private String folder;

    BrushPicker(String name, Supplier<Brush> current, Runnable close) {
        super(name, "Search brushes", TILE_WIDTH);
        this.current = current;
        this.close = close;
        folderButton.setName(name + ".Folder");
        folderButton.setToolTipText("Show the brushes of one folder");
        OverlayStyle.button(folderButton);
        folderButton.addActionListener(
                event -> OverlayStyle.popup(folderMenu()).show(folderButton, 0, folderButton.getHeight()));
        searchRow.add(folderButton);
        heightSlider.setName(name + ".Height");
        rotationSlider.setName(name + ".Rotation");
        addSlider(heightLabel, heightSlider, heightValue, "-200%",
                "<html>Only changes how the brushes look here, not how they paint.<br>"
                        + "100% draws them 100 blocks high, with a line every 10 blocks; below 0 as a hole.</html>");
        addSlider(rotationLabel, rotationSlider, rotationValue, "-180°",
                "<html>Only turns the brushes in this grid, not how they paint.<br>"
                        + "WorldPainter's own rotation turns the brush you paint with.</html>");
        heightValue.setText(peak + "%");
        rotationValue.setText(rotation + "°");
        heightSlider.addChangeListener(event -> {
            int height = Math.round(heightSlider.getValue() / 10f) * 10;
            heightValue.setText(height + "%");
            if (height == peak)
                return;
            peak = height;
            repaint();
        });
        rotationSlider.addChangeListener(event -> {
            rotation = rotationSlider.getValue() * ROTATION_STEP;
            rotationValue.setText(rotation + "°");
            repaint();
        });
    }

    private void addSlider(JLabel label, JSlider slider, JLabel value, String widest, String tooltip) {
        OverlayStyle.slider(slider);
        slider.setPreferredSize(new Dimension(140, 24));
        OverlayStyle.label(label, false);
        OverlayStyle.label(value, false);
        value.setText(widest); // room for it
        var size = value.getPreferredSize();
        value.setPreferredSize(new Dimension(size.width + 8, size.height));
        for (JComponent part : List.of(label, slider, value)) {
            part.setToolTipText(tooltip);
            headerRow.add(part);
        }
    }

    @Override
    protected void brightChanged() {
        for (JLabel label : List.of(heightLabel, heightValue, rotationLabel, rotationValue))
            label.setForeground(text());
        for (JSlider slider : List.of(heightSlider, rotationSlider))
            slider.setForeground(bright() ? OverlayStyle.INDIGO : OverlayStyle.ACCENT);
        super.brightChanged();
    }

    /** How high the brushes are drawn, in blocks. */
    static int peak() {
        return peak;
    }

    /** False if the library has no brushes to show. */
    boolean open(BrushLibrary library) {
        this.library = library;
        entries = library.brushes();
        if (entries.isEmpty())
            return false;
        heightSlider.setValue(peak); // the other brush tool may have changed them
        rotationSlider.setValue(rotation / ROTATION_STEP);
        folderButton.setVisible(folders().size() > 1);
        brightToggle().setSelected(state.bright);
        open(entries.stream().map(entry -> BrushPicture.name(entry.brush())).toList(), state.searched, state.scrolled);
        return true;
    }

    /** The picker closes: it opens again like this. */
    void remember() {
        state = new State(folder, searched(), scrolled(), bright());
    }

    private List<String> folders() {
        return entries.stream().map(BrushLibrary.Entry::folder).distinct().toList();
    }

    JPopupMenu folderMenu() {
        var menu = new JPopupMenu();
        var group = new ButtonGroup();
        addFolder(menu, group, ALL_FOLDERS, null);
        for (String choice : folders())
            addFolder(menu, group, choice, choice);
        return menu;
    }

    private void addFolder(JPopupMenu menu, ButtonGroup group, String text, String choice) {
        var item = new JRadioButtonMenuItem(text, choice == null ? folder == null : choice.equals(folder));
        item.addActionListener(event -> {
            show(choice);
            refilter();
        });
        group.add(item);
        menu.add(item);
    }

    private void show(String folder) {
        this.folder = folder;
        folderButton.setContent(folder == null ? ALL_FOLDERS : folder, null);
        setBounds(getBounds()); // the button's width changed
    }

    @Override
    protected void resetFilters() {
        show(folders().contains(state.folder) ? state.folder : null);
    }

    @Override
    protected boolean matches(int index) {
        return folder == null || folder.equals(entries.get(index).folder());
    }

    @Override
    protected String searchText(int index) {
        return super.searchText(index) + " " + entries.get(index).folder();
    }

    @Override
    protected String title() {
        return "Choose a brush";
    }

    @Override
    protected String hint() {
        return "For this and WorldPainter's other brush tools · click to select, double-click or Choose to use · Esc closes";
    }

    @Override
    protected String nothingFound() {
        return "No brush matches the search and folder";
    }

    @Override
    protected int currentItem() {
        Brush brush = BrushPicture.unrotated(current.get());
        for (int i = 0; i < entries.size(); i++)
            if (entries.get(i).brush() == brush)
                return i;
        return -1;
    }

    @Override
    protected void choose(int index) {
        library.select(entries.get(index).brush());
        close();
    }

    @Override
    protected void close() {
        close.run();
    }

    // ---- tiles, shared with the brush card on the map ----

    private static int profileHeight(int width) {
        return width * 2 / 5;
    }

    /** The brush as a mountain. */
    static Rectangle pictureRect(Rectangle tile) {
        return new Rectangle(tile.x + 8, tile.y + 8, tile.width - 16, tile.width - 16);
    }

    static int nameTop(Rectangle tile) {
        return tile.y + 8 + tile.width - 16 + 6 + profileHeight(tile.width) + 6;
    }

    @Override
    protected int tileHeight(int width, int nameLines) {
        return nameTop(new Rectangle(width, 0)) + nameLines * getFontMetrics(nameFont()).getHeight()
                + getFontMetrics(FOLDER_FONT).getHeight() + 8;
    }

    @Override
    protected void paintTile(Graphics2D g, Rectangle tile, int index, List<String> nameLines, boolean selected,
            boolean hovered) {
        paintSurface(g, tile, selected, hovered);
        BrushLibrary.Entry entry = entries.get(index);
        paintBrush(g, tile, entry.brush(), () -> rotation, this);
        int y = paintName(g, tile, nameTop(tile), nameLines);
        g.setFont(FOLDER_FONT);
        g.setColor(muted());
        var metrics = g.getFontMetrics();
        g.drawString(clip(entry.folder(), metrics, tile.width - 16), tile.x + 8, y + metrics.getAscent());
    }

    /**
     * The brush as a mountain and its profile.
     *
     * @param turned
     *            by how many degrees; asked again before a slow drawing starts
     */
    void paintBrush(Graphics2D g, Rectangle tile, Brush brush, IntSupplier turned, Component on) {
        var area = pictureRect(tile);
        var strip = new Rectangle(area.x, area.y + area.height + 6, area.width, profileHeight(tile.width));
        g.setColor(bright() ? new Color(0, 0, 0, 14) : new Color(255, 255, 255, 10));
        g.fill(OverlayStyle.rounded(area.x, area.y, area.width, area.height));
        g.fill(OverlayStyle.rounded(strip.x, strip.y, strip.width, strip.height));
        BrushPicture picture = BrushPicture.of(brush, peak, on);
        if (picture == null) {
            g.setFont(FOLDER_FONT);
            g.setColor(muted());
            String text = "loading";
            g.drawString(text, area.x + (area.width - g.getFontMetrics().stringWidth(text)) / 2,
                    area.y + area.height / 2);
            return;
        }
        int degrees = turned.getAsInt();
        int pixels = (int) Math.round(area.width * g.getTransform().getScaleX()); // of the screen
        g.drawImage(picture.mountain(pixels, degrees, peak, turned, on), area.x, area.y, area.width, area.height, null);
        paintCrossSection(g, strip, picture, degrees);
    }

    /**
     * From left to right through the centre, to scale: as steep as the 3D picture
     * says.
     */
    private void paintCrossSection(Graphics2D g, Rectangle strip, BrushPicture picture, int degrees) {
        double ground = peak < 0 ? strip.y + 3 : strip.y + strip.height - 3;
        // pixels per block: the brush over the whole width, or smaller for a high peak
        double scale = Math.min((double) strip.width / BrushPicture.SIZE,
                (strip.height - 6.0) / Math.max(Math.abs(peak), 1));
        double reach = strip.width / (scale * BrushPicture.SIZE); // of the strip, in brush radiuses
        var line = new Path2D.Double();
        for (int x = 0; x <= strip.width; x++) {
            double y = ground - scale * peak * picture.profile((2.0 * x / strip.width - 1) * reach, degrees);
            if (x == 0)
                line.moveTo(strip.x, y);
            else
                line.lineTo(strip.x + x, y);
        }
        var filled = new Path2D.Double(line);
        filled.lineTo(strip.x + strip.width, ground);
        filled.lineTo(strip.x, ground);
        filled.closePath();
        g.setColor(bright() ? new Color(94, 55, 175, 60) : OverlayStyle.ACCENT_SOFT);
        g.fill(filled);
        g.setColor(bright() ? OverlayStyle.INDIGO : OverlayStyle.ACCENT);
        g.setStroke(new BasicStroke(1.5f));
        g.draw(line);
    }
}

package org.ironsight.wpplugin.macromachine.Gui.ItemPicker;

import static org.ironsight.wpplugin.macromachine.i18n.Texts.tr;

import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import org.ironsight.wpplugin.macromachine.Gui.OverlayStyle;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.LucideIcons;

/**
 * A map tool's picker across the whole viewport: a searchable grid of tiles and
 * a large preview of the selected one. A click selects, a double click, Choose
 * or Enter chooses; clicking elsewhere or Esc closes; the wheel scrolls. A tool
 * says what its items are and paints their tiles.
 */
public abstract class GridPicker extends JComponent
{
    /** Width of a tile (px). */
    public static final int TILE = 150;
    protected static final int MARGIN = 32, GAP = 12;
    /** The search row, between the subtitle and the tiles. */
    protected static final int SEARCH_ROW_Y = 74, ROW_HEIGHT = 28;

    private final List<String> names = new ArrayList<>();
    /** Each name broken into lines that fit the tile, so it shows in full. */
    private final int tileWidth;
    private final List<List<String>> nameLines = new ArrayList<>();
    /** The items the search and filters let through, in their order. */
    private final List<Integer> visible = new ArrayList<>();
    /** All tiles are as tall as the longest name needs. */
    private int tileHeight = 300;
    private int hover = -1;
    private int scroll;
    /** The tile selected with a click; -1: still the current item. */
    private int selected = -1;

    private final JButton chooseButton = new JButton(tr("picker.choose"));
    /**
     * Bright mode: light backdrop and tiles, for dark pictures that vanish on
     * charcoal. Kept while the tool lives, so the picker reopens the way it was
     * left.
     */
    private final JToggleButton brightToggle = new JToggleButton(tr("picker.bright"),
            LucideIcons.icon("sun", 16, OverlayStyle.TEXT));
    /** Every word typed must appear in the item's search text (any case). */
    private final JTextField search;
    /** Left of the Bright button; empty unless the picker adds something. */
    protected final JPanel headerRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
    protected final JPanel searchRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));

    /**
     * @param name
     *            component name; its parts are named "name.Search", "name.Choose"
     *            and "name.Bright"
     * @param tileWidth
     *            of the grid's tiles; {@link #TILE} unless its pictures need more
     */
    protected GridPicker(String name, String searchHint, int tileWidth) {
        this.tileWidth = tileWidth;
        setName(name);
        setOpaque(false);
        setLayout(null);
        brightToggle.setName(name + ".Bright");
        brightToggle.setFocusable(false);
        brightToggle.setToolTipText(tr("picker.bright.tooltip"));
        brightToggle.getModel().addItemListener(event -> brightChanged());
        OverlayStyle.button(brightToggle);
        brightToggle.setSelectedIcon(LucideIcons.icon("sun", 16, OverlayStyle.ON_ACCENT));
        add(brightToggle);
        OverlayStyle.primaryButton(chooseButton);
        chooseButton.setName(name + ".Choose");
        chooseButton.setFocusable(false);
        chooseButton.setToolTipText(tr("picker.choose.tooltip"));
        chooseButton.addActionListener(event -> chooseSelected());
        add(chooseButton);
        search = searchField(searchHint);
        search.setName(name + ".Search");
        headerRow.setOpaque(false);
        add(headerRow);
        searchRow.setOpaque(false);
        searchRow.add(search);
        add(searchRow);
        var mouse = new Mouse();
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addMouseWheelListener(mouse);
    }

    // ---- what a tool says about its items ----

    protected abstract String title();

    /** Below the title: what the pick is for and how to use the picker. */
    protected abstract String hint();

    /** Instead of tiles, when the search and filters let nothing through. */
    protected abstract String nothingFound();

    /** The item in use, selected when the picker opens; -1 for none. */
    protected abstract int currentItem();

    /** Height of a tile {@code width} wide whose name takes that many lines. */
    protected abstract int tileHeight(int width, int nameLines);

    /** Paints a tile of the grid or, larger, the preview. */
    protected abstract void paintTile(Graphics2D g, Rectangle tile, int index, List<String> nameLines, boolean selected,
            boolean hovered);

    protected abstract void choose(int index);

    protected abstract void close();

    /** What the search looks through. */
    protected String searchText(int index) {
        return names.get(index);
    }

    /** The picker's own filters, besides the search. */
    protected boolean matches(int index) {
        return true;
    }

    /** Back to no filters; the picker opens. */
    protected void resetFilters() {
    }

    /** Clicks tick tiles instead of selecting one to choose. */
    protected boolean ticking() {
        return false;
    }

    protected void toggleTick(int index) {
    }

    /** A click on a part of a tile (or of the preview) that is its own control. */
    protected boolean clickedInside(int index, Rectangle tile, Point point) {
        return false;
    }

    /** The mouse is on a tile (or the preview); index -1: on none. */
    protected void hoveredInside(int index, Rectangle tile, Point point) {
    }

    /** Top of the tiles. */
    protected int header() {
        return 118;
    }

    protected void brightChanged() {
        repaint();
    }

    // ---- opening, searching, choosing ----

    /** Shows these items, without search and filters, ready to type a search. */
    protected final void open(List<String> itemNames) {
        open(itemNames, "", 0);
    }

    /**
     * Shows these items as they were searched and scrolled; typing replaces the
     * search.
     */
    protected final void open(List<String> itemNames, String searched, int scrolled) {
        names.clear();
        names.addAll(itemNames);
        nameLines.clear();
        for (String name : names)
            nameLines.add(wrap(name, getFontMetrics(nameFont()), tileWidth - 16));
        tileHeight = tileHeight(tileWidth, nameLines.stream().mapToInt(List::size).max().orElse(1));
        selected = -1;
        hover = -1;
        resetFilters();
        search.setText(searched);
        search.selectAll();
        scroll = scrolled;
        refilter();
        SwingUtilities.invokeLater(search::requestFocusInWindow); // type to search right away
    }

    protected final String searched() {
        return search.getText();
    }

    protected final int scrolled() {
        return scroll;
    }

    protected void refilter() {
        visible.clear();
        String[] words = search.getText().trim().toLowerCase(Locale.ROOT).split("\\s+");
        for (int i = 0; i < names.size(); i++) {
            String text = searchText(i).toLowerCase(Locale.ROOT);
            boolean found = true;
            for (String word : words)
                found &= text.contains(word);
            if (found && matches(i))
                visible.add(i);
        }
        scroll = Math.min(scroll, maxScroll());
        hover = -1;
        repaint();
    }

    /** The items the search and filters let through, in their order. */
    public final List<Integer> visibleItems() {
        return List.copyOf(visible);
    }

    /** Choose / Enter: the selected item, as a double click on it. */
    public final void chooseSelected() {
        int index = selectedItem();
        if (index >= 0)
            choose(index);
    }

    /** The item the preview shows, or -1. */
    public final int selectedItem() {
        int index = selected >= 0 ? selected : currentItem();
        return index >= 0 && index < names.size() ? index : -1;
    }

    public final JToggleButton brightToggle() {
        return brightToggle;
    }

    private JTextField searchField(String hint) {
        var field = new JTextField() {
            @Override
            protected void paintComponent(Graphics graphics) {
                super.paintComponent(graphics);
                if (!getText().isEmpty())
                    return;
                var g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g.setColor(OverlayStyle.TEXT_DISABLED);
                    g.setFont(getFont());
                    g.drawString(hint, getInsets().left,
                            (getHeight() + g.getFontMetrics().getAscent() - g.getFontMetrics().getDescent()) / 2);
                } finally {
                    g.dispose();
                }
            }
        };
        field.setColumns(16);
        field.setFont(OverlayStyle.font(Font.PLAIN, 13.5f));
        field.setBackground(OverlayStyle.FIELD);
        field.setForeground(OverlayStyle.TEXT);
        field.setCaretColor(OverlayStyle.TEXT);
        field.setSelectionColor(OverlayStyle.ACCENT_SOFT_SOLID);
        field.setSelectedTextColor(OverlayStyle.TEXT);
        field.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(OverlayStyle.BORDER),
                new EmptyBorder(3, 8, 3, 8)));
        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                refilter();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                refilter();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                refilter();
            }
        });
        keepKeys(field);
        field.addActionListener(event -> chooseSelected()); // Enter
        return field;
    }

    /**
     * For a text field on the picker: Esc closes the picker, typing stays in the
     * field.
     */
    private void keepKeys(JTextField field) {
        field.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.VK_ESCAPE)
                    close(); // like everywhere else on the picker
                else if (isText(event))
                    event.consume(); // not one of WorldPainter's shortcuts: digits set its intensity
            }
        });
    }

    /** The key types a character; the text field inserts it on KEY_TYPED. */
    private static boolean isText(KeyEvent event) {
        char character = event.getKeyChar();
        return character != KeyEvent.CHAR_UNDEFINED && !Character.isISOControl(character) && !event.isControlDown()
                && !event.isMetaDown();
    }

    private final class Mouse extends MouseAdapter
    {
        // press and release, not mouseClicked: Swing drops the click when the
        // mouse moves even a pixel in between, so many clicks did nothing
        private int pressedTile = -1;
        private boolean pressed;
        /** For double clicks: the tile clicked last and when. */
        private int lastClickedTile = -1;
        private long lastClickAt;

        @Override
        public void mouseMoved(MouseEvent event) {
            int index = tileAt(event.getPoint());
            if (index != hover) {
                hover = index;
                setCursor(Cursor.getPredefinedCursor(index >= 0 ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
                repaint();
            }
            var preview = previewBounds();
            if (index >= 0)
                hoveredInside(index, tileBounds(index), event.getPoint());
            else if (preview.contains(event.getPoint()) && selectedItem() >= 0)
                hoveredInside(selectedItem(), preview, event.getPoint());
            else
                hoveredInside(-1, new Rectangle(), event.getPoint());
        }

        @Override
        public void mouseExited(MouseEvent event) {
            hover = -1;
            hoveredInside(-1, new Rectangle(), event.getPoint());
            repaint();
        }

        @Override
        public void mousePressed(MouseEvent event) {
            pressed = SwingUtilities.isLeftMouseButton(event);
            pressedTile = pressed ? tileAt(event.getPoint()) : -1;
        }

        @Override
        public void mouseReleased(MouseEvent event) {
            if (!pressed || !SwingUtilities.isLeftMouseButton(event))
                return;
            pressed = false;
            Point point = event.getPoint();
            var preview = previewBounds();
            if (preview.contains(point)) {
                if (selectedItem() >= 0)
                    clickedInside(selectedItem(), preview, point);
                return;
            }
            int index = tileAt(point);
            if (index < 0 && pressedTile < 0)
                close();
            if (index < 0 || index != pressedTile || clickedInside(index, tileBounds(index), point))
                return;
            if (ticking()) {
                // a click anywhere on a tile ticks it; the picker stays open
                toggleTick(index);
                select(index);
                return;
            }
            // one click selects (the preview shows it), a second one chooses it
            long now = System.currentTimeMillis();
            Object interval = Toolkit.getDefaultToolkit().getDesktopProperty("awt.multiClickInterval");
            long limit = interval instanceof Integer value ? value : 500;
            if (index == lastClickedTile && now - lastClickAt <= limit) {
                lastClickedTile = -1;
                choose(index);
                return;
            }
            lastClickedTile = index;
            lastClickAt = now;
            select(index);
        }

        private void select(int index) {
            selected = index;
            repaint();
        }

        @Override
        public void mouseWheelMoved(MouseWheelEvent event) {
            scroll = Math.max(0, Math.min(maxScroll(), scroll + event.getWheelRotation() * 60));
            hover = tileAt(event.getPoint());
            repaint();
        }
    }

    // ---- palette: charcoal, or light in bright mode ----

    public final boolean bright() {
        return brightToggle.isSelected();
    }

    public final Color text() {
        return bright() ? new Color(22, 22, 22) : OverlayStyle.TEXT;
    }

    public final Color muted() {
        return bright() ? new Color(74, 74, 74) : OverlayStyle.TEXT_MUTED;
    }

    private Color tileFill(boolean selected, boolean hovered) {
        if (bright())
            return selected ? new Color(207, 202, 232) : hovered ? new Color(223, 223, 230) : new Color(214, 214, 214);
        return selected ? OverlayStyle.ACCENT_SOFT_SOLID : hovered ? OverlayStyle.SURFACE_HOVER : OverlayStyle.SURFACE;
    }

    private Color tileEdge(boolean selected, boolean hovered) {
        if (bright())
            return selected ? OverlayStyle.INDIGO : hovered ? new Color(60, 60, 60) : new Color(0, 0, 0, 40);
        return selected ? OverlayStyle.ACCENT : OverlayStyle.TEXT;
    }

    // ---- layout ----

    @Override
    public void setBounds(int x, int y, int width, int height) {
        super.setBounds(x, y, width, height);
        var size = brightToggle.getPreferredSize();
        // left of the close cross, level with the title
        brightToggle.setBounds(width - MARGIN - 24 - size.width, 36 - size.height / 2, size.width, size.height);
        var controls = headerRow.getComponentCount() == 0 ? new Dimension() : headerRow.getPreferredSize();
        headerRow.setBounds(brightToggle.getX() - 6 - controls.width, 36 - controls.height / 2, controls.width,
                controls.height);
        headerRow.validate();
        placeChooseButton();
        searchRow.setBounds(MARGIN - 6, SEARCH_ROW_Y, Math.min(searchRow.getPreferredSize().width, width - 2 * MARGIN),
                ROW_HEIGHT + 4);
        searchRow.validate();
    }

    /**
     * Below the preview, whose height follows its name; without one, at the top.
     */
    private void placeChooseButton() {
        var size = chooseButton.getPreferredSize();
        var preview = previewBounds();
        var bounds = preview.isEmpty()
                ? new Rectangle(headerRow.getX() - 8 - size.width, 36 - size.height / 2, size.width, size.height)
                : new Rectangle(preview.x + preview.width - size.width, preview.y + preview.height + 8, size.width,
                        size.height);
        if (!bounds.equals(chooseButton.getBounds()))
            chooseButton.setBounds(bounds);
        if (chooseButton.isVisible() == ticking())
            chooseButton.setVisible(!ticking());
    }

    /** Width the preview takes from the grid. */
    private int reserve() {
        int preview = previewWidth();
        return preview > 0 ? preview + GAP : 0;
    }

    /**
     * Width of the preview card on the right: three normal tiles, smaller where the
     * viewport is too short for it and the Choose button below, 0 (no preview)
     * where it leaves no room for a row of tiles.
     */
    private int previewWidth() {
        int width = 3 * TILE + 2 * GAP;
        int room = getHeight() - header() - 8 - chooseButton.getPreferredSize().height - GAP;
        while (width > tileWidth && previewHeight(width) > room)
            width -= 12;
        return width < tileWidth || getWidth() < 2 * MARGIN + tileWidth + GAP + width ? 0 : width;
    }

    private int previewHeight(int width) {
        return tileHeight(width, previewNameLines(width).size());
    }

    private List<String> previewNameLines(int width) {
        int index = selectedItem();
        return wrap(index < 0 ? "" : names.get(index), getFontMetrics(nameFont()), width - 16);
    }

    /** The preview card's bounds (empty without a preview). */
    public final Rectangle previewBounds() {
        int width = previewWidth();
        return width == 0
                ? new Rectangle()
                : new Rectangle(getWidth() - MARGIN - width, header(), width, previewHeight(width));
    }

    private int perRow() {
        return Math.max(1, (getWidth() - 2 * MARGIN - reserve() + GAP) / (tileWidth + GAP));
    }

    /** Where item {@code index} is; far away if it is filtered out. */
    public final Rectangle tileBounds(int index) {
        int slot = visible.indexOf(index);
        return slot < 0 ? new Rectangle(-10000, -10000, 0, 0) : slotBounds(slot, perRow(), reserve());
    }

    private Rectangle slotBounds(int slot, int perRow, int reserve) {
        int gridWidth = perRow * tileWidth + (perRow - 1) * GAP;
        int left = Math.max(MARGIN, (getWidth() - reserve - gridWidth) / 2);
        return new Rectangle(left + slot % perRow * (tileWidth + GAP),
                header() + slot / perRow * (tileHeight + GAP) - scroll, tileWidth, tileHeight);
    }

    private int maxScroll() {
        int perRow = perRow(), rows = (visible.size() + perRow - 1) / perRow;
        return Math.max(0, rows * (tileHeight + GAP) - GAP - (getHeight() - header() - MARGIN));
    }

    private int tileAt(Point point) {
        if (point.y < header() - GAP)
            return -1;
        int perRow = perRow(), reserve = reserve();
        for (int slot = 0; slot < visible.size(); slot++)
            if (slotBounds(slot, perRow, reserve).contains(point))
                return visible.get(slot);
        return -1;
    }

    // ---- painting ----

    @Override
    protected void paintComponent(Graphics graphics) {
        placeChooseButton(); // follows the preview's height
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(bright() ? new Color(189, 189, 189, 245) : new Color(22, 22, 22, 235));
            g.fillRect(0, 0, getWidth(), getHeight());

            g.setFont(OverlayStyle.font(Font.BOLD, 20f));
            g.setColor(text());
            g.drawString(title(), MARGIN, 40);
            g.setFont(OverlayStyle.font(Font.PLAIN, 13f));
            g.setColor(muted());
            g.drawString(hint(), MARGIN, 62);
            LucideIcons.paint(g, "x", new Point2D.Double(getWidth() - MARGIN, 36), 20, 0, muted(), null);

            g.clipRect(0, header() - GAP, getWidth(), getHeight());
            if (visible.isEmpty()) {
                g.setFont(OverlayStyle.font(Font.PLAIN, 14f));
                g.setColor(muted());
                g.drawString(nothingFound(), MARGIN, header() + 24);
            }
            int perRow = perRow(), reserve = reserve(), current = selectedItem();
            for (int slot = 0; slot < visible.size(); slot++) {
                var tile = slotBounds(slot, perRow, reserve);
                if (tile.y > getHeight() || tile.y + tile.height < header() - GAP)
                    continue;
                int index = visible.get(slot);
                paintTile(g, tile, index, nameLines.get(index), index == current, index == hover);
            }
            var preview = previewBounds();
            if (current >= 0 && !preview.isEmpty())
                paintTile(g, preview, current, previewNameLines(preview.width), false, false);
        } finally {
            g.dispose();
        }
    }

    /** A tile's surface with its edge. */
    public final void paintSurface(Graphics2D g, Rectangle tile, boolean selected, boolean hovered) {
        OverlayStyle.paintSurface(g, tile.x, tile.y, tile.width, tile.height, tileFill(selected, hovered));
        if (selected || hovered || bright()) {
            g.setColor(tileEdge(selected, hovered));
            g.setStroke(new BasicStroke(selected ? 2f : 1f));
            g.draw(OverlayStyle.rounded(tile.x + 1, tile.y + 1, tile.width - 2, tile.height - 2));
        }
    }

    /** A name's lines from {@code top} down; returns where they end. */
    public final int paintName(Graphics2D g, Rectangle tile, int top, List<String> lines) {
        g.setFont(nameFont());
        var metrics = g.getFontMetrics();
        g.setColor(text());
        int y = top;
        for (String line : lines) {
            g.drawString(line, tile.x + 8, y + metrics.getAscent());
            y += metrics.getHeight();
        }
        return y;
    }

    /** On a card that opens the picker, under the mouse: says what a click does. */
    public final void paintClickHint(Graphics2D g, Rectangle area, String hint) {
        g.setColor(bright() ? new Color(0, 0, 0, 14) : new Color(255, 255, 255, 16));
        g.fill(OverlayStyle.rounded(area.x, area.y, area.width, area.height));
        g.setColor(text());
        g.setStroke(new BasicStroke(1.5f));
        g.draw(OverlayStyle.rounded(area.x + 0.75, area.y + 0.75, area.width - 1.5, area.height - 1.5));
        g.setFont(OverlayStyle.font(Font.BOLD, 14f));
        var metrics = g.getFontMetrics();
        int w = metrics.stringWidth(hint) + 24, h = metrics.getHeight() + 10;
        int x = area.x + (area.width - w) / 2, y = area.y + (area.height - h) / 2;
        OverlayStyle.paintSurface(g, x, y, w, h, OverlayStyle.SURFACE);
        g.setColor(OverlayStyle.TEXT);
        g.drawString(hint, x + 12, y + 5 + metrics.getAscent());
    }

    public static Font nameFont() {
        return OverlayStyle.font(Font.BOLD, 13f);
    }

    /**
     * {@code text} in lines of at most {@code width} pixels: broken between words,
     * a word longer than a line broken between characters.
     */
    public static List<String> wrap(String text, FontMetrics metrics, int width) {
        var lines = new ArrayList<String>();
        var line = new StringBuilder();
        for (String word : text.trim().split("\\s+")) {
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (metrics.stringWidth(candidate) <= width) {
                line.setLength(0);
                line.append(candidate);
                continue;
            }
            if (!line.isEmpty()) {
                lines.add(line.toString());
                line.setLength(0);
            }
            // a word wider than the tile: as many characters per line as fit
            String rest = word;
            while (metrics.stringWidth(rest) > width) {
                int end = 1;
                while (end < rest.length() && metrics.stringWidth(rest.substring(0, end + 1)) <= width)
                    end++;
                lines.add(rest.substring(0, end));
                rest = rest.substring(end);
            }
            line.append(rest);
        }
        if (!line.isEmpty() || lines.isEmpty())
            lines.add(line.toString());
        return lines;
    }

    /**
     * {@code text} cut to {@code width} pixels, with an ellipsis if it is longer.
     */
    public static String clip(String text, FontMetrics metrics, int width) {
        if (metrics.stringWidth(text) <= width)
            return text;
        String ellipsis = "…";
        int end = text.length();
        while (end > 0 && metrics.stringWidth(text.substring(0, end) + ellipsis) > width)
            end--;
        return text.substring(0, end) + ellipsis;
    }
}

package org.ironsight.wpplugin.macromachine.Layers.HeightBrush;

import java.util.Arrays;
import java.util.Map;
import org.ironsight.wpplugin.macromachine.Layers.BrushTool.Positions;
import org.pepsoft.worldpainter.Dimension;

/**
 * The ground under the mountains and holes the Mountain mode made, so the
 * opposite mouse button can take them back. A position counts only while its
 * terrain is still what Mountain wrote: once undo or another tool changes it,
 * what is there now is its ground.
 */
final class MountainMemory
{
    private static final double STEPS = 256;
    private static final int NOTHING = -1;

    /** Blocks along a page, as a power of two. */
    private static final int PAGE_BITS = 5, PAGE_MASK = (1 << PAGE_BITS) - 1;

    /** A small square of the map, so only what Mountain touched takes memory. */
    static final class Page
    {
        /** WorldPainter's raw heights: before Mountain, and as Mountain left it. */
        final int[] ground = new int[1 << 2 * PAGE_BITS], written = new int[1 << 2 * PAGE_BITS];
        /**
         * Above the ground, with fractions: now, and after the tick that first covered
         * it.
         */
        final float[] rise = new float[1 << 2 * PAGE_BITS], entry = new float[1 << 2 * PAGE_BITS];

        Page() {
            Arrays.fill(written, NOTHING);
        }
    }

    private final Dimension dimension;
    private final Map<Long, Page> pages;
    /** The page looked up last: brushes go line by line. */
    private Page lastPage;
    private long lastKey;

    /**
     * @param pages
     *            what Mountain made in the dimension before; filled further
     */
    MountainMemory(Dimension dimension, Map<Long, Page> pages) {
        this.dimension = dimension;
        this.pages = pages;
    }

    /** 1 on a mountain, -1 in a hole, 0 on ground. */
    int side(int x, int y) {
        Page page = record(x, y);
        return page == null ? 0 : (int) Math.signum(page.rise[index(x, y)]);
    }

    /** The terrain with the fractions Mountain gave it; NaN off the map. */
    double height(int x, int y) {
        Page page = record(x, y);
        if (page != null)
            return toHeight(page.ground[index(x, y)]) + page.rise[index(x, y)];
        return Positions.onMap(dimension, x, y) ? toHeight(dimension.getRawHeightAt(x, y)) : Double.NaN;
    }

    double ground(int x, int y) {
        Page page = record(x, y);
        return toHeight(page == null ? dimension.getRawHeightAt(x, y) : page.ground[index(x, y)]);
    }

    /** Where the mountain or hole began at this position. */
    double entry(int x, int y) {
        Page page = record(x, y);
        return toHeight(page.ground[index(x, y)]) + page.entry[index(x, y)];
    }

    /**
     * Call before writing {@code height} to the terrain and {@link #written} after.
     */
    void build(int x, int y, double height) {
        int at = index(x, y);
        float rise = (float) (height - ground(x, y));
        boolean begins = side(x, y) != (int) Math.signum(rise);
        Page page = record(x, y);
        if (page == null) {
            page = pages.computeIfAbsent(key(x, y), missing -> new Page());
            lastPage = null;
            page.ground[at] = dimension.getRawHeightAt(x, y);
        }
        if (begins)
            page.entry[at] = rise;
        page.rise[at] = rise;
    }

    /** The terrain now is what Mountain made of it. */
    void written(int x, int y) {
        pages.get(key(x, y)).written[index(x, y)] = dimension.getRawHeightAt(x, y);
    }

    /** The position is ground again. */
    void forget(int x, int y) {
        pages.get(key(x, y)).written[index(x, y)] = NOTHING;
    }

    /** The position's page if it still holds for it, else null. */
    private Page record(int x, int y) {
        long key = key(x, y);
        if (lastPage == null || key != lastKey) {
            lastPage = pages.get(key);
            lastKey = key;
        }
        if (lastPage == null)
            return null;
        int written = lastPage.written[index(x, y)];
        return written != NOTHING && written == dimension.getRawHeightAt(x, y) ? lastPage : null;
    }

    private double toHeight(int raw) {
        return raw / STEPS + dimension.getMinHeight();
    }

    private static long key(int x, int y) {
        return ((long) (x >> PAGE_BITS) << 32) | ((y >> PAGE_BITS) & 0xFFFFFFFFL);
    }

    private static int index(int x, int y) {
        return (x & PAGE_MASK) | ((y & PAGE_MASK) << PAGE_BITS);
    }
}

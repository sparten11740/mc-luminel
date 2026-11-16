package dev.luminel.render;

import java.util.ArrayList;
import java.util.List;

/**
 * Where each light's visibility volume lies in the texture that holds them all: rectangles packed on shelves, rows of
 * the texture each as tall as the first rectangle put there, left to right. A shelf whose rectangles have all gone is
 * filled again from its left. When a rectangle finds no room the volumes are packed again from the top, tallest first,
 * and when even that fails the texture grows, twice as tall and then twice as wide, up to {@link #MOST_EDGE}.
 */
final class VisibilityAtlas {
    /** The texture's first edge, in texels. */
    static final int FIRST_EDGE = 1024;
    /** The longest edge the texture grows to, in texels: 4096 by 4096 RGBA8 texels is 64 MB. */
    static final int MOST_EDGE = 4096;
    /**
     * A rectangle goes on a shelf no more than this many times as tall as itself, so short ones do not waste tall
     * shelves.
     */
    private static final int MOST_SHELF_RATIO = 2;

    private int width = FIRST_EDGE;
    private int height = FIRST_EDGE;
    private final List<Shelf> shelves = new ArrayList<>();
    /** Where the next shelf would start, in texels from the top. */
    private int top;
    /** Whether any rectangle has ever been placed, so that the texture is needed at its size. */
    private boolean used;

    /** A row of the texture holding rectangles of up to its height, filled left to right. */
    private static final class Shelf {
        final int y;
        final int height;
        int used;
        int live;

        Shelf(int y, int height) {
            this.y = y;
            this.height = height;
        }
    }

    int width() {
        return width;
    }

    int height() {
        return height;
    }

    /** Whether any rectangle has ever been placed. */
    boolean used() {
        return used;
    }

    /** A place for a rectangle, as {@code x | y << 16}, or -1 when the texture has no room left for it. */
    int place(int rectWidth, int rectHeight) {
        for (Shelf shelf : shelves) {
            if (shelf.height >= rectHeight && shelf.height <= rectHeight * MOST_SHELF_RATIO
                && width - shelf.used >= rectWidth) {
                return putOn(shelf, rectWidth);
            }
        }
        if (rectWidth > width || top + rectHeight > height) {
            return -1;
        }
        Shelf shelf = new Shelf(top, rectHeight);
        shelves.add(shelf);
        top += rectHeight;
        return putOn(shelf, rectWidth);
    }

    private int putOn(Shelf shelf, int rectWidth) {
        used = true;
        int x = shelf.used;
        shelf.used += rectWidth;
        shelf.live++;
        return x | shelf.y << 16;
    }

    /** Gives a rectangle's place back. */
    void free(int place) {
        int y = place >>> 16;
        for (Shelf shelf : shelves) {
            if (shelf.y == y) {
                shelf.live--;
                if (shelf.live == 0) {
                    shelf.used = 0;
                }
                return;
            }
        }
    }

    /** Forgets every place, to pack the rectangles again from the top. */
    void clear() {
        shelves.clear();
        top = 0;
    }

    /** Whether the texture can grow larger still. */
    boolean canGrow() {
        return height < MOST_EDGE || width < MOST_EDGE;
    }

    /** Makes the texture larger, twice as tall or else twice as wide, forgetting every place; false at its largest. */
    boolean grow() {
        if (height < MOST_EDGE) {
            height *= 2;
        } else if (width < MOST_EDGE) {
            width *= 2;
        } else {
            return false;
        }
        clear();
        return true;
    }
}

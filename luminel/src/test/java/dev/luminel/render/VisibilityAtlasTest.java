package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Where the visibility volumes lie in their texture: rectangles left to right on shelves as tall as the first put there,
 * a short one kept off a much taller shelf, a shelf filled again from its left once emptied, no place once the texture
 * is full, and the texture growing twice as tall and then twice as wide, up to its largest.
 */
class VisibilityAtlasTest {
    /** A reach-8 volume's rectangle: five slices of 17 by 17 a row, four rows. */
    private static final int WIDTH = 85;
    private static final int HEIGHT = 68;

    @Test
    void rectanglesGoLeftToRightOnShelves() {
        VisibilityAtlas atlas = new VisibilityAtlas();
        assertFalse(atlas.used(), "no texture needed before the first rectangle");
        assertEquals(0, atlas.place(WIDTH, HEIGHT));
        assertTrue(atlas.used());
        assertEquals(WIDTH, atlas.place(WIDTH, HEIGHT), "beside the first");
        assertEquals(HEIGHT << 16, atlas.place(WIDTH, HEIGHT / 3), "a third as tall, on a shelf of its own");
        int across = VisibilityAtlas.FIRST_EDGE / WIDTH;
        for (int more = 2; more < across; more++) {
            atlas.place(WIDTH, HEIGHT);
        }
        assertEquals((HEIGHT + HEIGHT / 3) << 16, atlas.place(WIDTH, HEIGHT), "the first shelf full, a new one");
    }

    @Test
    void anEmptiedShelfIsFilledAgainFromItsLeft() {
        VisibilityAtlas atlas = new VisibilityAtlas();
        int first = atlas.place(WIDTH, HEIGHT);
        int second = atlas.place(WIDTH, HEIGHT);
        atlas.free(first);
        assertEquals(2 * WIDTH, atlas.place(WIDTH, HEIGHT), "a shelf still holding one goes on from its right");
        atlas.free(second);
        atlas.free(2 * WIDTH);
        assertEquals(0, atlas.place(WIDTH, HEIGHT), "emptied, from its left again");
    }

    @Test
    void theTextureGrowsTallerThenWiderUpToItsLargest() {
        VisibilityAtlas atlas = new VisibilityAtlas();
        assertEquals(-1, atlas.place(VisibilityAtlas.FIRST_EDGE, VisibilityAtlas.FIRST_EDGE + 1), "too tall for it");
        assertTrue(atlas.grow());
        assertEquals(VisibilityAtlas.FIRST_EDGE * 2, atlas.height());
        assertEquals(VisibilityAtlas.FIRST_EDGE, atlas.width());
        assertEquals(0, atlas.place(VisibilityAtlas.FIRST_EDGE, VisibilityAtlas.FIRST_EDGE + 1));
        while (atlas.height() < VisibilityAtlas.MOST_EDGE) {
            assertTrue(atlas.grow());
        }
        assertTrue(atlas.grow());
        assertEquals(VisibilityAtlas.FIRST_EDGE * 2, atlas.width(), "then wider");
        while (atlas.width() < VisibilityAtlas.MOST_EDGE) {
            assertTrue(atlas.grow());
        }
        assertFalse(atlas.grow(), "no larger than its largest");
    }
}

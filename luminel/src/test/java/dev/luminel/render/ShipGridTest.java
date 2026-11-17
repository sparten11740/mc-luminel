package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A ship's grid of blocks that stop light: blocks addressed in plot coordinates 20 million blocks out, the box grown a
 * block, rows read at once within the budget then one section a frame again, bits flipped, chunks read again, change
 * counts, and no grid for a ship with no blocks or one too large.
 */
class ShipGridTest {
    /** The least block of the tests' ship in its plot, as far out as Sable's plots lie. */
    private static final int PLOT_X = 20_481_032;
    private static final int PLOT_Y = 128;
    private static final int PLOT_Z = 20_481_040;
    /** How long the tests' level takes to read a section, in nanoseconds. */
    private static final long READ_NANOS = 10_000;
    /** A budget no frame spends, for reading the whole grid at once. */
    private static final long UNSPENT = Long.MAX_VALUE / 2;

    /** The tests' clock, in nanoseconds, which only reading a section moves. */
    private long now;
    /** The sections the level was asked for, in order, each as {x, y, z}. */
    private final List<List<Integer>> asked = new ArrayList<>();

    /** The tests' level: each section's first block and the ship's deck, 40 by 20 at its least y, stop light. */
    private boolean read(int sectionX, int sectionY, int sectionZ, long[] bits, int[] tints, byte[] shapes) {
        now += READ_NANOS;
        asked.add(List.of(sectionX, sectionY, sectionZ));
        bits[0] |= 1L;
        for (int block = 0; block < SectionSlots.SECTION_VOLUME; block++) {
            int x = (sectionX << 4) + (block & 15);
            int y = (sectionY << 4) + (block >> 8);
            int z = (sectionZ << 4) + (block >> 4 & 15);
            if (onDeck(x, y, z)) {
                bits[block >> 6] |= 1L << block;
            }
        }
        return false;
    }

    private static boolean onDeck(int x, int y, int z) {
        return y == PLOT_Y && x >= PLOT_X && x < PLOT_X + 40 && z >= PLOT_Z && z < PLOT_Z + 20;
    }

    /** The grid of a deck 40 by 20 blocks, one block thick, read whole. */
    private ShipGrid deck() {
        ShipGrid grid = over(PLOT_X, PLOT_Y, PLOT_Z, PLOT_X + 39, PLOT_Y, PLOT_Z + 19);
        grid.update(this::read, UNSPENT, () -> now);
        return grid;
    }

    @Test
    void aShipsBlocksAreAddressedAtTheirPlacesInItsPlot() {
        ShipGrid grid = deck();
        assertTrue(grid.stopsLight(PLOT_X, PLOT_Y, PLOT_Z));
        assertTrue(grid.stopsLight(PLOT_X + 39, PLOT_Y, PLOT_Z + 19));
        assertFalse(grid.stopsLight(PLOT_X + 40, PLOT_Y, PLOT_Z + 19), "past the deck");
        assertFalse(grid.stopsLight(PLOT_X, PLOT_Y + 1, PLOT_Z), "over it");
        assertFalse(grid.stopsLight(20, PLOT_Y, 30), "in the world, far from the plot");
    }

    @Test
    void theGridTakesTheSectionsOfTheShipsBoxGrownABlock() {
        ShipGrid grid = over(PLOT_X, PLOT_Y, PLOT_Z, PLOT_X + 39, PLOT_Y, PLOT_Z + 19);
        assertEquals(4 * 3 * 2, grid.sections(), "x from the block before the deck, y from the block under it");
        assertEquals(grid.sections(), ShipGrid.sectionsOver(PLOT_X, PLOT_Y, PLOT_Z, PLOT_X + 39, PLOT_Y,
            PLOT_Z + 19));
        assertTrue(grid.covers(PLOT_X + 2, PLOT_Y, PLOT_Z, PLOT_X + 39, PLOT_Y + 1, PLOT_Z + 19));
        assertFalse(grid.covers(PLOT_X, PLOT_Y, PLOT_Z, PLOT_X + 60, PLOT_Y, PLOT_Z + 19), "the ship grown past it");
    }

    @Test
    void aRowOfSixteenBlocksIsReadAtOnce() {
        ShipGrid grid = deck();
        assertEquals(0xFFFF, grid.stopsLightRow(PLOT_X + 8, PLOT_Y, PLOT_Z), "the deck fills the row");
        assertEquals(1, grid.stopsLightRow(PLOT_X, PLOT_Y - 16, PLOT_Z), "a section's first block, under the deck");
        assertEquals(0, grid.stopsLightRow(PLOT_X + 200, PLOT_Y, PLOT_Z), "none outside the grid");
    }

    @Test
    void aBlockChangedAboardFlipsItsBitAndCountsAChange() {
        ShipGrid grid = deck();
        long mark = grid.changes();
        grid.set(PLOT_X + 5, PLOT_Y + 1, PLOT_Z + 5, true);
        assertTrue(grid.stopsLight(PLOT_X + 5, PLOT_Y + 1, PLOT_Z + 5));
        assertTrue(grid.changedSince(PLOT_X + 5 >> 4, PLOT_Y + 1 >> 4, PLOT_Z + 5 >> 4, mark));
        assertFalse(grid.changedSince(PLOT_X + 35 >> 4, PLOT_Y >> 4, PLOT_Z >> 4, mark), "another section");
        assertFalse(grid.changedSince(0, 0, 0, mark), "a section it does not hold");
        long flipped = grid.changes();
        grid.set(PLOT_X + 5, PLOT_Y + 1, PLOT_Z + 5, true);
        grid.set(PLOT_X + 500, PLOT_Y, PLOT_Z, true);
        assertEquals(flipped, grid.changes(), "no change for a bit already set, nor for a block outside the grid");
    }

    @Test
    void aBlockChangedBeforeItsSectionIsReadWaitsForTheReading() {
        ShipGrid grid = over(PLOT_X, PLOT_Y, PLOT_Z, PLOT_X + 39, PLOT_Y, PLOT_Z + 19);
        grid.set(PLOT_X + 5, PLOT_Y + 1, PLOT_Z + 5, true);
        assertFalse(grid.stopsLight(PLOT_X + 5, PLOT_Y + 1, PLOT_Z + 5));
        assertEquals(0, grid.changes());
    }

    @Test
    void sectionsAreReadWithinTheBudgetThenOneAgainEachFrame() {
        ShipGrid grid = over(PLOT_X, PLOT_Y, PLOT_Z, PLOT_X + 39, PLOT_Y, PLOT_Z + 19);
        grid.update(this::read, 0, () -> now);
        assertEquals(1, grid.sectionsRead(), "at least one, though no time is left");
        grid.update(this::read, 3 * READ_NANOS, () -> now);
        assertEquals(4, grid.sectionsRead());
        grid.update(this::read, UNSPENT, () -> now);
        assertEquals(grid.sections(), grid.sectionsRead());
        asked.clear();
        grid.update(this::read, UNSPENT, () -> now);
        grid.update(this::read, UNSPENT, () -> now);
        assertEquals(2, asked.size(), "every section read, one more a frame");
        assertTrue(!asked.get(0).equals(asked.get(1)), "in turn");
    }

    @Test
    void aChunkArrivingHasItsSectionsReadAgain() {
        ShipGrid grid = deck();
        grid.chunkChanged(PLOT_X >> 4, PLOT_Z >> 4);
        assertEquals(grid.sections() - 2, grid.sectionsRead(), "the chunk's two sections, under the deck and at it");
        assertTrue(grid.stopsLight(PLOT_X, PLOT_Y, PLOT_Z), "its bits kept until read");
        asked.clear();
        grid.update(this::read, UNSPENT, () -> now);
        assertEquals(2, asked.size());
        assertEquals(grid.sections(), grid.sectionsRead());
        grid.chunkChanged(0, 0);
        assertEquals(grid.sections(), grid.sectionsRead(), "a chunk outside the grid changes nothing");
    }

    @Test
    void aShipWithNoBlocksOrTooLargeHasNoGrid() {
        assertNull(over(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE,
            Integer.MIN_VALUE, Integer.MIN_VALUE), "Sable's empty box");
        int x = PLOT_X & -16;
        int y = PLOT_Y & -16;
        int z = PLOT_Z & -16;
        ShipGrid largest = over(x + 1, y + 1, z + 1, x + 126, y + 126, z + 126);
        assertEquals(ShipGrid.MOST_SECTIONS, largest.sections(), "a hull of 126 blocks a side, grown to 128");
        assertNull(over(x + 1, y + 1, z + 1, x + 127, y + 126, z + 126), "a block wider: a ninth section");
    }

    @Test
    void theBlocksStoppingLightAreCounted() {
        ShipGrid grid = over(PLOT_X, PLOT_Y, PLOT_Z, PLOT_X + 39, PLOT_Y, PLOT_Z + 19);
        grid.update((sectionX, sectionY, sectionZ, bits, tints, shapes) -> false, UNSPENT, () -> now);
        grid.set(PLOT_X, PLOT_Y, PLOT_Z, true);
        grid.set(PLOT_X + 20, PLOT_Y, PLOT_Z + 3, true);
        grid.set(PLOT_X + 39, PLOT_Y, PLOT_Z + 19, true);
        assertEquals(3, grid.blocksStoppingLight());
    }

    /** A ship's grid over that box of its plot, as {@link ShipGrid#over} makes it, with room for shapes. */
    private static ShipGrid over(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        return ShipGrid.over(minX, minY, minZ, maxX, maxY, maxZ, new BlockShapes(), () -> true);
    }
}

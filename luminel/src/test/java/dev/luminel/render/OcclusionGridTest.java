package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The grid of blocks that stop light round the camera: its addressing, rows of 16 read at once, the window, reading
 * nearest first within the budget then one section a frame again, slots reused as the camera moves, a change flipping
 * one bit, chunks arriving and leaving, each slot noting when it last changed, and the tints of the sections holding
 * glass.
 */
class OcclusionGridTest {
    /** How long the tests' level takes to read a section, in nanoseconds. */
    private static final long READ_NANOS = 10_000;
    /** A budget no frame spends, for reading the whole window at once. */
    private static final long UNSPENT = Long.MAX_VALUE / 2;

    /** The tests' clock, in nanoseconds, which only reading a section moves. */
    private long now;
    /** The sections the level was asked for, in order, each as {x, y, z}. */
    private final List<List<Integer>> asked = new ArrayList<>();
    /** A tint the tests' level gives the second block of the section at the least corner of the camera's, or none. */
    private int glass = GlassTints.NONE;
    /** The shapes the tests' grids name blocks' shapes by, and a bottom slab's and a top slab's names there. */
    private final BlockShapes shapes = new BlockShapes();
    private final int bottomSlab = shapes.nameOf(new byte[] {0, 0, 0, 16, 8, 16});
    private final int topSlab = shapes.nameOf(new byte[] {0, 8, 0, 16, 16, 16});
    /** The shape the tests' level gives that section's third block ({@link BlockShapes}), or none. */
    private int slab = BlockShapes.NONE;

    @Test
    void aSectionsSlotAndABlocksBitAreAsTheGridLaysThemOut() {
        assertEquals(0, OcclusionGrid.slot(0, 0, 0));
        assertEquals(1, OcclusionGrid.slot(1, 0, 0));
        assertEquals(8, OcclusionGrid.slot(0, 0, 1));
        assertEquals(64, OcclusionGrid.slot(0, 1, 0));
        assertEquals(511, OcclusionGrid.slot(-1, -1, -1));
        assertEquals(0, OcclusionGrid.slot(8, -8, 16));
        assertEquals(1, SectionSlots.inSection(1, 0, 0));
        assertEquals(16, SectionSlots.inSection(0, 0, 1));
        assertEquals(256, SectionSlots.inSection(0, 1, 0));
        assertEquals(4095, SectionSlots.inSection(-1, -1, -1));
    }

    @Test
    void aRowOfSixteenBlocksIsReadAtOnce() {
        OcclusionGrid grid = readGrid(0.5, 0.5, 0.5);
        grid.set(-3, 21, 9, true);
        grid.set(-16, 21, 9, true);
        assertEquals(1 << 13 | 1, grid.stopsLightRow(-10, 21, 9), "x -16 to -1, the block of least x lowest");
        assertEquals(1, grid.stopsLightRow(0, 0, 0), "a section's first block, read from the level");
        assertEquals(0, grid.stopsLightRow(16 * 5, 0, 0), "none outside the window");
    }

    @Test
    void theWindowHoldsFourSectionsBeforeTheCamerasAndThreeAfter() {
        OcclusionGrid grid = new OcclusionGrid(shapes);
        assertFalse(grid.holds(0, 0, 0), "a grid not yet following a camera holds nothing");
        grid.follow(0.5, 15.9, 0.5);
        assertTrue(grid.holds(-4, -4, -4));
        assertTrue(grid.holds(3, 3, 3));
        assertFalse(grid.holds(4, 0, 0));
        assertFalse(grid.holds(0, -5, 0));
        grid.follow(-0.5, 0.5, 0.5);
        assertTrue(grid.holds(-5, 0, 0), "a camera just west of zero is in section -1");
        assertFalse(grid.holds(3, 0, 0));
    }

    @Test
    void sectionsAreReadNearestTheCameraFirstWithinTheBudget() {
        OcclusionGrid grid = new OcclusionGrid(shapes);
        grid.follow(40.5, -20.5, 70.5);
        grid.update(this::readFirstBlocks, READ_NANOS * 5 / 2, () -> now);
        assertEquals(3, grid.sectionsRead(), "reads go on until the budget is spent");
        assertEquals(List.of(2, -2, 4), asked.get(0), "the camera's own section first");
        asked.forEach(section -> assertTrue(distanceSquared(section, 2, -2, 4) <= 1, "then those beside it"));
        grid.update(this::readFirstBlocks, 0, () -> now);
        assertEquals(4, grid.sectionsRead(), "a spent budget still reads one section a frame");
        assertFalse(grid.stopsLight(16 * 3, 16 * 3, 16 * 3), "a section not read yet counts as clear");
    }

    @Test
    void onceEverySectionIsReadOneIsReadAgainEachFrameInTurn() {
        OcclusionGrid grid = readGrid(0.5, 0.5, 0.5);
        asked.clear();
        for (int frame = 0; frame < OcclusionGrid.SLOTS; frame++) {
            grid.update(this::readFirstBlocks, UNSPENT, () -> now);
        }
        assertEquals(OcclusionGrid.SLOTS, asked.size(), "one a frame");
        assertEquals(OcclusionGrid.SLOTS, new HashSet<>(asked).size(), "each in turn");
    }

    @Test
    void movingIntoTheNextSectionReadsOnlyTheSectionsComingIn() {
        OcclusionGrid grid = readGrid(0.5, 0.5, 0.5);
        assertTrue(grid.stopsLight(-64, 0, 0));
        assertTrue(grid.stopsLight(48, 0, 0));
        grid.follow(16.5, 0.5, 0.5);
        assertEquals(OcclusionGrid.SLOTS - 64, grid.sectionsRead(), "the 64 sections coming in wait to be read");
        assertFalse(grid.stopsLight(-64, 0, 0), "a section gone out is no longer held");
        assertFalse(grid.stopsLight(64, 0, 0), "the one taking its slot is clear until read");
        assertTrue(grid.stopsLight(48, 0, 0), "a section still in keeps its blocks");
        asked.clear();
        grid.update(this::readFirstBlocks, UNSPENT, () -> now);
        assertEquals(64, asked.size());
        asked.forEach(section -> assertEquals(4, section.get(0), "only the sections coming in are read"));
        assertTrue(grid.stopsLight(64, 0, 0));
    }

    @Test
    void aJumpBeyondTheWindowHasEverySectionReadAgain() {
        OcclusionGrid grid = readGrid(0.5, 0.5, 0.5);
        grid.follow(0.5, 0.5, 16.0 * 8 + 0.5);
        assertEquals(0, grid.sectionsRead());
        assertFalse(grid.stopsLight(0, 0, 16 * 8), "the slot of the section once at 0 0 0 is cleared for its new one");
    }

    @Test
    void aBlockChangeFlipsOneBitAndMarksOnlyItsSlotChanged() {
        OcclusionGrid grid = readGrid(0.5, 0.5, 0.5);
        long mark = grid.changes();
        grid.set(5, 6, 7, true);
        assertTrue(grid.stopsLight(5, 6, 7));
        assertTrue(grid.changedSince(0, 0, 0, mark), "section 0 0 0's slot changed");
        assertFalse(grid.changedSince(1, 0, 0, mark), "and no other");
        mark = grid.changes();
        grid.set(5, 6, 7, true);
        assertFalse(grid.changedSince(0, 0, 0, mark), "a block already stopping light changes nothing");
        grid.set(0, 0, 0, false);
        assertFalse(grid.stopsLight(0, 0, 0));
        assertTrue(grid.changedSince(0, 0, 0, mark));
        grid.set(16 * 4, 0, 0, true);
        assertFalse(grid.stopsLight(16 * 4, 0, 0), "a block outside the window is not held");
        grid.follow(16.5, 0.5, 0.5);
        grid.set(16 * 4 + 1, 0, 0, true);
        assertFalse(grid.stopsLight(16 * 4 + 1, 0, 0), "a section not read yet waits to be read whole");
    }

    @Test
    void aChunkArrivingIsReadAgainAndOneLeavingIsCleared() {
        OcclusionGrid grid = readGrid(0.5, 0.5, 0.5);
        long mark = grid.changes();
        grid.chunkLeft(-1, 2);
        assertFalse(grid.stopsLight(-16, 0, 32));
        assertEquals(OcclusionGrid.SLOTS, grid.sectionsRead(), "a chunk gone leaves nothing to read");
        for (int sectionY = -OcclusionGrid.SECTIONS_BEFORE; sectionY < 4; sectionY++) {
            assertTrue(grid.changedSince(-1, sectionY, 2, mark), "each of its eight sections in the window");
        }
        assertFalse(grid.changedSince(0, 0, 2, mark));
        grid.chunkArrived(-1, 2);
        assertEquals(OcclusionGrid.SLOTS - 8, grid.sectionsRead());
        asked.clear();
        grid.update(this::readFirstBlocks, UNSPENT, () -> now);
        asked.forEach(section -> assertEquals(List.of(-1, 2), List.of(section.get(0), section.get(2))));
        assertTrue(grid.stopsLight(-16, 0, 32));
        grid.chunkLeft(20, 0);
        assertEquals(OcclusionGrid.SLOTS, grid.sectionsRead(), "a chunk outside the window is no concern");
    }

    @Test
    void eachSlotNotesWhenItLastChanged() {
        OcclusionGrid grid = new OcclusionGrid(shapes);
        assertEquals(0, grid.changes(), "a fresh grid has changed nothing");
        grid.follow(0.5, 0.5, 0.5);
        long cleared = grid.changes();
        assertEquals(OcclusionGrid.SLOTS, cleared, "every slot cleared as the window is first placed");
        grid.update(this::readFirstBlocks, UNSPENT, () -> now);
        long read = grid.changes();
        assertEquals(cleared + OcclusionGrid.SLOTS, read, "and each changed again as its first block is read");
        grid.update(this::readFirstBlocks, UNSPENT, () -> now);
        assertEquals(read, grid.changes(), "a section read again as it was changes nothing");
        grid.set(16 * 3 + 1, 0, 0, true);
        assertTrue(grid.changedSince(3, 0, 0, read));
        assertFalse(grid.changedSince(2, 0, 0, read));
        grid.follow(16.5, 0.5, 0.5);
        assertTrue(grid.changedSince(4, 0, 0, read), "a section coming into the window takes a changed slot");
        assertTrue(grid.changedSince(-4, 0, 0, read), "whose slot is the one gone out");
    }

    @Test
    void onlyASectionHoldingGlassKeepsTints() {
        glass = 0xFFFF6464;
        OcclusionGrid grid = readGrid(0.5, 0.5, 0.5);
        assertEquals(glass, grid.tintsOf(1, 0, 0)[1], "the glass, as read");
        assertEquals(GlassTints.NONE, grid.tintsOf(1, 0, 0)[0], "the block beside it stops light, and tints nothing");
        assertEquals(null, grid.tintsOf(16, 0, 0), "a section without glass keeps none");
        assertTrue(grid.anyTints(-8, -8, -8, 8, 8, 8));
        assertFalse(grid.anyTints(16, 0, 0, 40, 20, 30), "sections without glass only");
        long read = grid.changes();
        grid.setTint(1, 0, 0, glass);
        assertEquals(read, grid.changes(), "the same tint changes nothing");
        grid.setTint(1, 0, 0, 0xFF6464FF);
        assertTrue(grid.changedSince(0, 0, 0, read), "another tint changes the section");
        grid.setTint(20, 0, 0, glass);
        assertEquals(glass, grid.tintsOf(20, 0, 0)[SectionSlots.inSection(20, 0, 0)], "glass placed where none was");
        glass = GlassTints.NONE;
        grid.chunkArrived(0, 0);
        grid.update(this::readFirstBlocks, UNSPENT, () -> now);
        assertEquals(null, grid.tintsOf(1, 0, 0), "glass gone as its section is read again");
    }

    @Test
    void aSectionWhoseGlassIsAllBrokenHoldsNoTints() {
        glass = 0xFFFF6464;
        OcclusionGrid grid = readGrid(0.5, 0.5, 0.5);
        grid.setTint(1, 0, 0, GlassTints.NONE);
        assertEquals(null, grid.tintsOf(1, 0, 0), "the only glass broken");
        assertFalse(grid.anyTints(-8, -8, -8, 8, 8, 8));
    }

    @Test
    void everySectionReadAgainTakesTheLevelsTintsAsTheyAreNow() {
        glass = 0xFFFF6464;
        OcclusionGrid grid = readGrid(0.5, 0.5, 0.5);
        glass = 0xFF6464FF;
        grid.readAllAgain();
        assertEquals(0xFFFF6464, grid.tintsOf(1, 0, 0)[1], "kept until read again");
        grid.update(this::readFirstBlocks, UNSPENT, () -> now);
        assertEquals(0xFF6464FF, grid.tintsOf(1, 0, 0)[1], "as the level's colours give it now");
    }

    @Test
    void aSlotClearedOrTakenByAnotherSectionDropsItsTints() {
        glass = 0xFFFF6464;
        OcclusionGrid grid = readGrid(0.5, 0.5, 0.5);
        grid.chunkLeft(0, 0);
        assertEquals(null, grid.tintsOf(1, 0, 0), "the chunk gone");
        grid = readGrid(0.5, 0.5, 0.5);
        grid.follow(16 * 8 + 0.5, 0.5, 0.5);
        assertEquals(null, grid.tintsOf(16 * 8 + 1, 0, 0), "the slot the glass's section left, taken by another");
    }

    @Test
    void onlyASectionHoldingShapesKeepsThem() {
        slab = bottomSlab;
        OcclusionGrid grid = readGrid(0.5, 0.5, 0.5);
        assertEquals(slab, grid.shapesOf(2, 0, 0)[2], "the slab, as read");
        assertEquals(null, grid.shapesOf(16, 0, 0), "a section without any keeps none");
        assertEquals(1, grid.sectionsWithShapes());
        assertTrue(grid.anyShapes(-8, -8, -8, 8, 8, 8));
        assertFalse(grid.anyShapes(16, 0, 0, 40, 20, 30), "sections without any only");
        long read = grid.changes();
        grid.setShape(2, 0, 0, slab);
        assertEquals(read, grid.changes(), "the same shape changes nothing");
        grid.setShape(2, 0, 0, topSlab);
        assertTrue(grid.changedSince(0, 0, 0, read), "another shape changes the section");
        grid.setShape(20, 0, 0, slab);
        assertEquals(2, grid.sectionsWithShapes(), "a slab placed where none was");
        grid.setShape(20, 0, 0, BlockShapes.NONE);
        assertEquals(null, grid.shapesOf(20, 0, 0), "its only slab broken");
        slab = BlockShapes.NONE;
        grid.chunkArrived(0, 0);
        grid.update(this::readFirstBlocks, UNSPENT, () -> now);
        assertEquals(null, grid.shapesOf(2, 0, 0), "the slab gone as its section is read again");
        assertEquals(0, grid.sectionsWithShapes());
    }

    @Test
    void aSlotClearedDropsItsShapes() {
        slab = bottomSlab;
        OcclusionGrid grid = readGrid(0.5, 0.5, 0.5);
        grid.chunkLeft(0, 0);
        assertEquals(null, grid.shapesOf(2, 0, 0), "the chunk gone");
        assertEquals(0, grid.sectionsWithShapes());
    }

    /** A grid following a camera at that place, every section of its window read. */
    private OcclusionGrid readGrid(double x, double y, double z) {
        OcclusionGrid grid = new OcclusionGrid(shapes);
        grid.follow(x, y, z);
        grid.update(this::readFirstBlocks, UNSPENT, () -> now);
        assertEquals(OcclusionGrid.SLOTS, grid.sectionsRead());
        return grid;
    }

    /**
     * The tests' level: every section's first block, at its least corner, stops light, and the next is {@link #glass}
     * and the one after {@link #slab} in the section at the least corner of the camera's; reading one takes a while.
     */
    private boolean readFirstBlocks(int sectionX, int sectionY, int sectionZ, long[] bits, int[] tints, byte[] names) {
        asked.add(List.of(sectionX, sectionY, sectionZ));
        bits[0] = 1L;
        now += READ_NANOS;
        boolean tinted = glass != GlassTints.NONE && sectionX == 0 && sectionY == 0 && sectionZ == 0;
        tints[1] = tinted ? glass : GlassTints.NONE;
        names[2] = (byte) (sectionX == 0 && sectionY == 0 && sectionZ == 0 ? slab : BlockShapes.NONE);
        return tinted;
    }

    private static int distanceSquared(List<Integer> section, int x, int y, int z) {
        int dx = section.get(0) - x;
        int dy = section.get(1) - y;
        int dz = section.get(2) - z;
        return dx * dx + dy * dy + dz * dz;
    }
}

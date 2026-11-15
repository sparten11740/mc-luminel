package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The grid of blocks that stop light round the camera: sections and blocks addressed as every shader finds them, the
 * window from four sections before the camera's to three after, sections read nearest first within the budget and
 * then one again each frame in turn, slots reused round the window as the camera moves, a block's change flipping one
 * bit, chunks arriving read again and leaving cleared, the changed slots handed over in runs, and the coarse level of
 * bricks saying which bricks of 4 by 4 by 4 blocks hold one that stops light.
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

    @Test
    void aSectionsSlotAndABlocksBitAreAsEveryShaderFindsThem() {
        assertEquals(0, OcclusionGrid.slot(0, 0, 0));
        assertEquals(1, OcclusionGrid.slot(1, 0, 0));
        assertEquals(8, OcclusionGrid.slot(0, 0, 1));
        assertEquals(64, OcclusionGrid.slot(0, 1, 0));
        assertEquals(511, OcclusionGrid.slot(-1, -1, -1));
        assertEquals(0, OcclusionGrid.slot(8, -8, 16));
        assertEquals(1, OcclusionGrid.bit(1, 0, 0));
        assertEquals(16, OcclusionGrid.bit(0, 0, 1));
        assertEquals(256, OcclusionGrid.bit(0, 1, 0));
        assertEquals(4095, OcclusionGrid.bit(-1, -1, -1));
        OcclusionGrid grid = readGrid(0.5, 0.5, 0.5);
        runs(grid);
        grid.set(-3, 21, 9, true);
        int bit = OcclusionGrid.bit(-3, 21, 9);
        List<Run> runs = runs(grid);
        assertEquals(1, runs.size());
        assertEquals(OcclusionGrid.slot(-1, 1, 0) * OcclusionGrid.SLOT_BYTES, runs.get(0).offset());
        assertEquals(1 << (bit & 7), runs.get(0).bytes().get(bit >> 3),
            "the block's bit, the lowest of its byte first");
    }

    @Test
    void theWindowHoldsFourSectionsBeforeTheCamerasAndThreeAfter() {
        OcclusionGrid grid = new OcclusionGrid();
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
        OcclusionGrid grid = new OcclusionGrid();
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
        runs(grid);
        grid.set(5, 6, 7, true);
        assertTrue(grid.stopsLight(5, 6, 7));
        assertEquals(List.of(new Span(0, OcclusionGrid.SLOT_BYTES)), spans(grid), "section 0 0 0's slot alone");
        grid.set(5, 6, 7, true);
        assertEquals(List.of(), spans(grid), "a block already stopping light changes nothing");
        grid.set(0, 0, 0, false);
        assertFalse(grid.stopsLight(0, 0, 0));
        assertEquals(List.of(new Span(0, OcclusionGrid.SLOT_BYTES)), spans(grid));
        grid.set(16 * 4, 0, 0, true);
        assertFalse(grid.stopsLight(16 * 4, 0, 0), "a block outside the window is not held");
        grid.follow(16.5, 0.5, 0.5);
        grid.set(16 * 4 + 1, 0, 0, true);
        assertFalse(grid.stopsLight(16 * 4 + 1, 0, 0), "a section not read yet waits to be read whole");
    }

    @Test
    void aChunkArrivingIsReadAgainAndOneLeavingIsCleared() {
        OcclusionGrid grid = readGrid(0.5, 0.5, 0.5);
        runs(grid);
        grid.chunkLeft(-1, 2);
        assertFalse(grid.stopsLight(-16, 0, 32));
        assertEquals(OcclusionGrid.SLOTS, grid.sectionsRead(), "a chunk gone leaves nothing to read");
        List<Span> cleared = new ArrayList<>();
        for (int sectionY = 0; sectionY < OcclusionGrid.SECTIONS; sectionY++) {
            cleared.add(new Span(OcclusionGrid.slot(-1, sectionY, 2) * OcclusionGrid.SLOT_BYTES,
                OcclusionGrid.SLOT_BYTES));
        }
        assertEquals(cleared, spans(grid), "each of its eight sections in the window, in slot order");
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
    void theChangedSlotsAreHandedOverInRunsOnce() {
        OcclusionGrid grid = new OcclusionGrid();
        assertEquals(List.of(new Span(0, OcclusionGrid.BYTES)), spans(grid),
            "a fresh grid hands over every slot, so the renderer's buffer starts clear");
        grid.follow(0.5, 0.5, 0.5);
        grid.update(this::readFirstBlocks, UNSPENT, () -> now);
        runs(grid);
        grid.set(16 * 3 + 1, 0, 0, true);
        grid.set(16 * 4 - 1, 0, 0, true);
        grid.set(0, 0, 16 * 2 + 1, true);
        int slotBytes = OcclusionGrid.SLOT_BYTES;
        assertEquals(List.of(new Span(3 * slotBytes, slotBytes), new Span(16 * slotBytes, slotBytes)), spans(grid));
        assertEquals(List.of(), spans(grid), "each change is handed over once");
        grid.set(16 * 3 + 2, 0, 0, true);
        grid.set(-16 * 4, 0, 0, false);
        assertEquals(List.of(new Span(3 * slotBytes, 2 * slotBytes)), spans(grid),
            "neighbouring slots go up as one run");
    }

    @Test
    void theBricksSayWhichBricksOfFourByFourByFourHoldABlockThatStopsLight() {
        assertEquals(0, OcclusionGrid.brick(3, 3, 3));
        assertEquals(1, OcclusionGrid.brick(4, 0, 0));
        assertEquals(4, OcclusionGrid.brick(0, 0, 4));
        assertEquals(16, OcclusionGrid.brick(0, 4, 0));
        assertEquals(63, OcclusionGrid.brick(-1, -1, -1));
        List<Run> fresh = brickRuns(new OcclusionGrid());
        assertEquals(List.of(new Span(0, OcclusionGrid.BRICK_BYTES)), fresh.stream()
            .map(run -> new Span(run.offset(), run.bytes().remaining())).toList(), "every brick slot, at first");
        OcclusionGrid grid = readGrid(0.5, 0.5, 0.5);
        assertTrue(grid.brickStopsLight(1, 2, 3), "the brick holding a section's first block, read from the level");
        assertFalse(grid.brickStopsLight(4, 0, 0), "the brick beside it holds none");
        runs(grid);
        grid.set(6, 9, 13, true);
        assertTrue(grid.brickStopsLight(5, 8, 12), "a block set fills its brick");
        grid.set(7, 10, 14, true);
        grid.set(6, 9, 13, false);
        assertTrue(grid.brickStopsLight(5, 8, 12), "which another block of it still fills");
        grid.set(7, 10, 14, false);
        assertFalse(grid.brickStopsLight(5, 8, 12), "and once the last goes, the brick is air");
        List<Run> changed = brickRuns(grid);
        assertEquals(1, changed.size());
        assertEquals(0, changed.get(0).offset(), "section 0 0 0's brick slot");
        assertEquals(1L, changed.get(0).bytes().order(ByteOrder.LITTLE_ENDIAN).getLong(0), "its first brick alone");
    }

    /** A grid following a camera at that place, every section of its window read. */
    private OcclusionGrid readGrid(double x, double y, double z) {
        OcclusionGrid grid = new OcclusionGrid();
        grid.follow(x, y, z);
        grid.update(this::readFirstBlocks, UNSPENT, () -> now);
        assertEquals(OcclusionGrid.SLOTS, grid.sectionsRead());
        return grid;
    }

    /** The tests' level: every section's first block, at its least corner, stops light; reading one takes a while. */
    private void readFirstBlocks(int sectionX, int sectionY, int sectionZ, long[] bits) {
        asked.add(List.of(sectionX, sectionY, sectionZ));
        bits[0] = 1L;
        now += READ_NANOS;
    }

    /** The runs of changed slots' blocks a grid hands over now, which counts them uploaded. */
    private static List<Run> runs(OcclusionGrid grid) {
        List<Run> runs = new ArrayList<>();
        grid.upload((offset, bytes) -> runs.add(new Run(offset, bytes)), (offset, bytes) -> { });
        return runs;
    }

    /** The runs of changed slots' bricks a grid hands over now, which counts them uploaded. */
    private static List<Run> brickRuns(OcclusionGrid grid) {
        List<Run> runs = new ArrayList<>();
        grid.upload((offset, bytes) -> { }, (offset, bytes) -> runs.add(new Run(offset, bytes)));
        return runs;
    }

    /** Where the runs of changed slots a grid hands over now lie, which counts them uploaded. */
    private static List<Span> spans(OcclusionGrid grid) {
        return runs(grid).stream().map(run -> new Span(run.offset(), run.bytes().remaining())).toList();
    }

    private static int distanceSquared(List<Integer> section, int x, int y, int z) {
        int dx = section.get(0) - x;
        int dy = section.get(1) - y;
        int dz = section.get(2) - z;
        return dx * dx + dy * dy + dz * dz;
    }

    /** A run of changed bytes as the grid hands it over: where it lies in the renderer's buffer, and the bytes. */
    private record Run(int offset, ByteBuffer bytes) {
    }

    /** Where a run lies in the renderer's buffer, in bytes. */
    private record Span(int offset, int length) {
    }
}

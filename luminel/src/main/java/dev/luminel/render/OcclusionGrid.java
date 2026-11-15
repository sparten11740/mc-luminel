package dev.luminel.render;

import java.util.Comparator;
import java.util.function.IntConsumer;
import java.util.function.LongSupplier;
import java.util.stream.IntStream;

/**
 * The blocks round the camera that stop light, one bit a block, from which the lights' visibility volumes are worked
 * out ({@link VisibilityVolume}): a window of 8 by 8 by 8 sections, 128 blocks a side, from four sections before the
 * camera's to three after it on each axis, so the camera is never nearer than 48 blocks to its edge. Each section's
 * 4096 bits fill a slot of 512 bytes ({@link SectionSlots}), and the slots fill one buffer of 256 KB: a section's slot
 * is {@code ((sy & 7) * 8 + (sz & 7)) * 8 + (sx & 7)} by its section coordinates, and a block's bit within it
 * {@code ((y & 15) * 16 + (z & 15)) * 16 + (x & 15)}, the lowest bit of each byte first, so a row of 16 blocks along x
 * is two bytes.
 *
 * <p>The slots are reused round the window like a torus: as the camera passes into another section the window moves
 * with it, and only the sections coming in take the slots of those going out, cleared until they are read. Sections
 * are read from the level nearest the camera first, within a time budget each frame; one not read yet counts as
 * clear, so light passes it for the frames until it is. A block changing flips its bit, a chunk arriving has its
 * sections read again and one going clears them, and once every section is read one more is read again each frame, in
 * turn, as a safety net for any change the grid was not told of. Each slot notes when it last changed, by a count of
 * changes, so that a volume can tell whether a block in its box has changed since it was worked out.
 */
public final class OcclusionGrid extends SectionSlots {
    /** The window's edge, in sections. */
    public static final int SECTIONS = 8;
    /** How many sections of the window lie before the camera's own on each axis; the rest, less one, after it. */
    public static final int SECTIONS_BEFORE = 4;
    /** A section's edge, in blocks. */
    public static final int SECTION_BLOCKS = 16;
    /** The bits of a section, one a block. */
    public static final int SECTION_BITS = SECTION_BLOCKS * SECTION_BLOCKS * SECTION_BLOCKS;
    /** A section's slot, in bytes. */
    public static final int SLOT_BYTES = SECTION_BITS / Byte.SIZE;
    /** The slots of the window, one a section. */
    public static final int SLOTS = SECTIONS * SECTIONS * SECTIONS;
    /** The whole window, in bytes: 256 KB. */
    public static final int BYTES = SLOTS * SLOT_BYTES;
    /** A section's bits as longs, which the level's reader fills. */
    public static final int SECTION_LONGS = SECTION_BITS / Long.SIZE;
    /** The window's offsets from its least corner, as slot-ordered numbers, nearest the camera's section first. */
    private static final int[] NEAREST_FIRST = IntStream.range(0, SLOTS).boxed()
        .sorted(Comparator.comparingInt(OcclusionGrid::distanceFromCamera)).mapToInt(Integer::intValue).toArray();

    /** The window's least corner, in sections, once it follows a camera. */
    private int leastX;
    private int leastY;
    private int leastZ;
    private boolean placed;
    /** Where the safety net reads next, among the window's offsets nearest first. */
    private int checked;

    /**
     * Reads a section of the level for the grid: which of its blocks stop light, each as the bit the grid lays out,
     * {@code bits[i >> 6]}'s bit {@code i & 63} for the block numbered i in its section. {@code bits} come cleared, and
     * a section whose chunk is not loaded, or which lies above or below the level, leaves them so.
     */
    public interface Sections {
        void read(int sectionX, int sectionY, int sectionZ, long[] bits);
    }

    /** A grid following no camera yet, every slot waiting to be read once it does. */
    public OcclusionGrid() {
        super(SLOTS);
    }

    /** The slot of a section, by its section coordinates, as every shader finds it. */
    public static int slot(int sectionX, int sectionY, int sectionZ) {
        return ((sectionY & (SECTIONS - 1)) * SECTIONS + (sectionZ & (SECTIONS - 1))) * SECTIONS
            + (sectionX & (SECTIONS - 1));
    }

    /** A block's bit within its section's slot, by its block coordinates. */
    public static int bit(int x, int y, int z) {
        return ((y & (SECTION_BLOCKS - 1)) * SECTION_BLOCKS + (z & (SECTION_BLOCKS - 1))) * SECTION_BLOCKS
            + (x & (SECTION_BLOCKS - 1));
    }

    /**
     * Moves the window to keep the camera at that place, in world blocks, in its section four from the window's least
     * corner: the sections coming in take the slots of those going out, cleared until they are read.
     */
    public void follow(double x, double y, double z) {
        int newX = sectionOf(x) - SECTIONS_BEFORE;
        int newY = sectionOf(y) - SECTIONS_BEFORE;
        int newZ = sectionOf(z) - SECTIONS_BEFORE;
        if (placed && newX == leastX && newY == leastY && newZ == leastZ) {
            return;
        }
        boolean wasPlaced = placed;
        int oldX = leastX;
        int oldY = leastY;
        int oldZ = leastZ;
        leastX = newX;
        leastY = newY;
        leastZ = newZ;
        placed = true;
        for (int offset = 0; offset < SLOTS; offset++) {
            int sectionX = newX + offset % SECTIONS;
            int sectionY = newY + offset / (SECTIONS * SECTIONS);
            int sectionZ = newZ + offset / SECTIONS % SECTIONS;
            if (!wasPlaced || !within(sectionX - oldX, sectionY - oldY, sectionZ - oldZ)) {
                clear(slot(sectionX, sectionY, sectionZ), false);
            }
        }
    }

    /** Whether the window holds that section, by its section coordinates. */
    public boolean holds(int sectionX, int sectionY, int sectionZ) {
        return placed && within(sectionX - leastX, sectionY - leastY, sectionZ - leastZ);
    }

    @Override
    int slotOf(int sectionX, int sectionY, int sectionZ) {
        return holds(sectionX, sectionY, sectionZ) ? slot(sectionX, sectionY, sectionZ) : -1;
    }

    /**
     * Whether the slot a section takes round the window has changed since {@code mark}: for a section outside the
     * window, the slot another section has taken from it, so a volume reaching a section gone out is worked out again.
     */
    @Override
    public boolean changedSince(int sectionX, int sectionY, int sectionZ, long mark) {
        return changedSince(slot(sectionX, sectionY, sectionZ), mark);
    }

    /** Has a chunk's sections in the window read again, as the chunk arrives with blocks the grid has not read. */
    public void chunkArrived(int chunkX, int chunkZ) {
        forColumn(chunkX, chunkZ, this::readAgain);
    }

    /** Clears a chunk's sections in the window, as the chunk goes; they are read again if it comes back. */
    public void chunkLeft(int chunkX, int chunkZ) {
        forColumn(chunkX, chunkZ, slot -> clear(slot, true));
    }

    /**
     * Reads sections from the level, nearest the camera first, while {@code clock} (in nanoseconds) says the budget
     * is not spent, at least one when any waits; once none waits, reads one again, in turn, as a safety net.
     */
    public void update(Sections sections, long budgetNanos, LongSupplier clock) {
        if (!placed) {
            return;
        }
        if (waiting() == 0) {
            checked = (checked + 1) % SLOTS;
            readOffset(sections, NEAREST_FIRST[checked]);
            return;
        }
        long deadline = clock.getAsLong() + budgetNanos;
        for (int at = nextWaiting(0); at < SLOTS; at = nextWaiting(at + 1)) {
            readOffset(sections, NEAREST_FIRST[at]);
            if (clock.getAsLong() >= deadline) {
                return;
            }
        }
    }

    /** The first offset waiting to be read, among the window's offsets nearest first from {@code from} on. */
    private int nextWaiting(int from) {
        int at = from;
        while (at < SLOTS && isRead(slotOfOffset(NEAREST_FIRST[at]))) {
            at++;
        }
        return at;
    }

    /** How many of the window's sections hold their blocks as read, of {@link #SLOTS}. */
    public int sectionsRead() {
        return SLOTS - waiting();
    }

    /** Reads the section at that offset in the window into its slot. */
    private void readOffset(Sections sections, int offset) {
        readSection(sections, leastX + offset % SECTIONS, leastY + offset / (SECTIONS * SECTIONS),
            leastZ + offset / SECTIONS % SECTIONS);
    }

    /** Does something to the slot of each of a chunk's sections in the window. */
    private void forColumn(int chunkX, int chunkZ, IntConsumer action) {
        if (!placed || chunkX - leastX < 0 || chunkX - leastX >= SECTIONS || chunkZ - leastZ < 0
            || chunkZ - leastZ >= SECTIONS) {
            return;
        }
        for (int sectionY = leastY; sectionY < leastY + SECTIONS; sectionY++) {
            action.accept(slot(chunkX, sectionY, chunkZ));
        }
    }

    /** The slot of the section at that offset in the window. */
    private int slotOfOffset(int offset) {
        return slot(leastX + offset % SECTIONS, leastY + offset / (SECTIONS * SECTIONS),
            leastZ + offset / SECTIONS % SECTIONS);
    }

    /** Whether an offset from the window's least corner, in sections, lies within it. */
    private static boolean within(int offsetX, int offsetY, int offsetZ) {
        return offsetX >= 0 && offsetX < SECTIONS && offsetY >= 0 && offsetY < SECTIONS && offsetZ >= 0
            && offsetZ < SECTIONS;
    }

    /** The section a world coordinate falls in. */
    private static int sectionOf(double coordinate) {
        return (int) Math.floor(coordinate) >> SECTION_SHIFT;
    }

    /** How far an offset in the window, numbered as its slot is, lies from the camera's section, squared. */
    private static int distanceFromCamera(int offset) {
        int x = offset % SECTIONS - SECTIONS_BEFORE;
        int y = offset / (SECTIONS * SECTIONS) - SECTIONS_BEFORE;
        int z = offset / SECTIONS % SECTIONS - SECTIONS_BEFORE;
        return x * x + y * y + z * z;
    }
}

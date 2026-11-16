package dev.luminel.render;

import java.util.function.LongSupplier;

/**
 * The blocks round the camera that stop light, one bit a block, from which the lights' visibility volumes are worked
 * out ({@link VisibilityVolume}): the window of 8 by 8 by 8 sections round the camera ({@link SectionWindow}), 128
 * blocks a side, so the camera is never nearer than 48 blocks to its edge. Each section's 4096 bits fill a slot of 512
 * bytes ({@link Occupancy}), and the slots fill one buffer of 256 KB: a section's slot is
 * {@code ((sy & 7) * 8 + (sz & 7)) * 8 + (sx & 7)} by its section coordinates, and a block's bit within it
 * {@code ((y & 15) * 16 + (z & 15)) * 16 + (x & 15)}, the lowest bit of each byte first, so a row of 16 blocks along x
 * is two bytes.
 *
 * <p>The slots are reused round the window like a torus, the sections coming in as the camera moves cleared until they
 * are read, nearest the camera first within a time budget each frame; one not read yet counts as clear, so light
 * passes it for the frames until it is. A block changing flips its bit, a chunk arriving has its sections read again
 * and one going clears them, and the window reads one section again each frame, in turn, as a safety net. Each slot
 * notes when it last changed, by a count of changes, so that a volume can tell whether a block in its box has changed
 * since it was worked out.
 */
public final class OcclusionGrid extends Occupancy {
    /** How many sections of the window lie before the camera's own on each axis; the rest, less one, after it. */
    public static final int SECTIONS_BEFORE = SectionWindow.SECTIONS_BEFORE;
    /** The slots of the window, one a section. */
    public static final int SLOTS = SectionWindow.SLOTS;

    /** The window of sections round the camera the slots hold. */
    private final SectionWindow window;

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
        this(new SectionWindow());
    }

    private OcclusionGrid(SectionWindow window) {
        super(window, SLOTS);
        this.window = window;
    }

    /** The slot of a section, by its section coordinates, as every shader finds it. */
    public static int slot(int sectionX, int sectionY, int sectionZ) {
        return SectionWindow.slot(sectionX, sectionY, sectionZ);
    }

    /**
     * Moves the window to keep the camera at that place, in world blocks, in its section four from the window's least
     * corner: the sections coming in take the slots of those going out, cleared until they are read.
     */
    public void follow(double x, double y, double z) {
        window.follow(x, y, z, slot -> clear(slot, false));
    }

    /** Whether the window holds that section, by its section coordinates. */
    public boolean holds(int sectionX, int sectionY, int sectionZ) {
        return window.holds(sectionX, sectionY, sectionZ);
    }

    /**
     * Whether the slot a section takes round the window has changed since {@code mark}: for a section outside the
     * window, the slot another section has taken from it, so a volume reaching a section gone out is worked out again.
     */
    @Override
    boolean changedSince(int sectionX, int sectionY, int sectionZ, long mark) {
        return changedSince(slot(sectionX, sectionY, sectionZ), mark);
    }

    /** Has a chunk's sections in the window read again, as the chunk arrives with blocks the grid has not read. */
    public void chunkArrived(int chunkX, int chunkZ) {
        window.forColumn(chunkX, chunkZ, this::readAgain);
    }

    /** Clears a chunk's sections in the window, as the chunk goes; they are read again if it comes back. */
    public void chunkLeft(int chunkX, int chunkZ) {
        window.forColumn(chunkX, chunkZ, slot -> clear(slot, true));
    }

    /**
     * Reads sections from the level, nearest the camera first, while {@code clock} (in nanoseconds) says the budget
     * is not spent, at least one when any waits; once none waits, reads one again, in turn, as a safety net.
     */
    public void update(Sections sections, long budgetNanos, LongSupplier clock) {
        readSections((sectionX, sectionY, sectionZ) -> readSection(sections, sectionX, sectionY, sectionZ),
            budgetNanos, clock);
    }

    /** How many of the window's sections hold their blocks as read, of {@link #SLOTS}. */
    public int sectionsRead() {
        return SLOTS - waiting();
    }
}

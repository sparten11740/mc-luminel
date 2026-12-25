package dev.luminel.render;

import java.util.function.LongSupplier;

/**
 * The blocks round the camera that stop light, one bit a block, and those that tint it ({@link Occupancy}), in the
 * window of sections round the camera ({@link SectionWindow}), from which the lights' visibility volumes are worked
 * out. A section not read yet counts as clear, so light passes it until it is; a chunk arriving has its sections read
 * again, one leaving clears them.
 */
public final class OcclusionGrid extends Occupancy {
    /** How many sections of the window lie before the camera's own on each axis; the rest, less one, after it. */
    public static final int SECTIONS_BEFORE = SectionWindow.SECTIONS_BEFORE;
    /** The slots of the window, one a section. */
    public static final int SLOTS = SectionWindow.SLOTS;

    /** The window of sections round the camera the slots hold. */
    private final SectionWindow window;

    /**
     * Reads which of a section's blocks stop light: bit {@code i & 63} of {@code bits[i >> 6]} for the block numbered i
     * in its section; unless {@code tints} is null, each other block's tint ({@link GlassTints}) at its number; and
     * each other block's shape's name ({@link BlockShapes}) at its number; whether any block tints. All come cleared;
     * a section not loaded, or outside the level, leaves them so.
     */
    public interface Sections {
        boolean read(int sectionX, int sectionY, int sectionZ, long[] bits, int[] tints, byte[] shapes);
    }

    /** A grid following no camera yet, every slot waiting to be read once it does, naming blocks' shapes by those. */
    OcclusionGrid(BlockShapes shapes) {
        this(new SectionWindow(), shapes);
    }

    private OcclusionGrid(SectionWindow window, BlockShapes shapes) {
        super(window, SLOTS, true, shapes, () -> true);
        this.window = window;
    }

    /** The slot of a section, by its section coordinates. */
    public static int slot(int sectionX, int sectionY, int sectionZ) {
        return SectionWindow.slot(sectionX, sectionY, sectionZ);
    }

    /** Moves the window with the camera, at that place in world blocks, clearing each slot coming in until read. */
    public void follow(double x, double y, double z) {
        window.follow(x, y, z, slot -> clear(slot, false));
    }

    /** Moves the window over a volume's box, of up to 113 blocks a side, unless it lies within it. */
    void cover(VisibilityVolume box) {
        int shift = SectionSlots.SECTION_SHIFT;
        boolean covered = holds(box.leastX >> shift, box.leastY >> shift, box.leastZ >> shift)
            && holds(box.leastX + box.sizeX - 1 >> shift, box.leastY + box.sizeY - 1 >> shift,
                box.leastZ + box.sizeZ - 1 >> shift);
        if (!covered) {
            int before = SECTIONS_BEFORE << shift;
            follow(box.leastX + before, box.leastY + before, box.leastZ + before);
        }
    }

    /** Notes a block's new state: whether it stops light, its tint and its shape's name. */
    void blockChanged(int x, int y, int z, boolean stopsLight, int tint, int shape) {
        set(x, y, z, stopsLight);
        setTint(x, y, z, tint);
        setShape(x, y, z, shape);
    }

    /** Whether the window holds that section, by its section coordinates. */
    public boolean holds(int sectionX, int sectionY, int sectionZ) {
        return window.holds(sectionX, sectionY, sectionZ);
    }

    /**
     * Whether the slot a section takes round the window has changed since {@code mark}: for a section gone out of the
     * window, the slot another has taken from it, so a volume reaching it is worked out again.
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

    /** Reads sections from the level, nearest the camera first, within {@code budgetNanos} by {@code clock}. */
    public void update(Sections sections, long budgetNanos, LongSupplier clock) {
        readSections((sectionX, sectionY, sectionZ) -> readSection(sections, sectionX, sectionY, sectionZ),
            budgetNanos, clock);
    }

    /** How many of the window's sections hold their blocks as read, of {@link #SLOTS}. */
    public int sectionsRead() {
        return SLOTS - waiting();
    }
}

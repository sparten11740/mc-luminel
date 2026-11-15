package dev.luminel.render;

import java.util.function.LongSupplier;

/**
 * The blocks of one of Sable's ships that stop light, one bit a block, at their places in the ship's plot, for the
 * shadows its hull casts: a box of sections over the box of the ship's blocks grown a block each way, each section's
 * bits in a slot laid out as the grid round the camera lays its own ({@link SectionSlots}), the slots one after
 * another, x fastest, then z, then y. It is kept as that grid is ({@link OcclusionGrid}): read from the level within a
 * budget each frame, a block changing flips its bit, a chunk arriving has its sections read again, and once every
 * section is read one more is read again each frame, in turn, as a safety net; each slot notes when it last changed.
 * A ship whose box would take more than {@link #MOST_SECTIONS} sections has none.
 */
public final class ShipGrid extends SectionSlots {
    /** The most sections a ship's grid takes, 256 KB of slots: as many as a cube of 128 blocks a side takes. */
    public static final int MOST_SECTIONS = 512;
    /** How far the grid reaches beyond the box of the ship's blocks each way, in blocks. */
    private static final int GROWN = 1;

    /** The grid's least section, in section coordinates, and its size in sections along each axis. */
    private final int leastX;
    private final int leastY;
    private final int leastZ;
    private final int sizeX;
    private final int sizeY;
    private final int sizeZ;
    /** Where the safety net reads next, by slot. */
    private int checked;

    private ShipGrid(int leastX, int leastY, int leastZ, int sizeX, int sizeY, int sizeZ) {
        super(sizeX * sizeY * sizeZ);
        this.leastX = leastX;
        this.leastY = leastY;
        this.leastZ = leastZ;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
    }

    /**
     * The grid for a ship whose blocks fill that box of its plot, its least block's x, y and z and its most's,
     * inclusive, in level blocks; null when the box is empty or would take more than {@link #MOST_SECTIONS} sections.
     */
    public static ShipGrid over(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        long sections = sections(minX, maxX) * sections(minY, maxY) * sections(minZ, maxZ);
        if (sections <= 0 || sections > MOST_SECTIONS) {
            return null;
        }
        return new ShipGrid(section(minX - GROWN), section(minY - GROWN), section(minZ - GROWN),
            (int) sections(minX, maxX), (int) sections(minY, maxY), (int) sections(minZ, maxZ));
    }

    /**
     * How many sections a box of a ship's blocks takes, grown a block each way, as {@link #over} would make its grid;
     * 0 for an empty box.
     */
    public static long sectionsOver(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        return sections(minX, maxX) * sections(minY, maxY) * sections(minZ, maxZ);
    }

    /** Whether the grid's sections hold the whole of that box of a ship's blocks, grown a block each way. */
    public boolean covers(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        return holds(section(minX - GROWN), section(minY - GROWN), section(minZ - GROWN))
            && holds(section(maxX + GROWN), section(maxY + GROWN), section(maxZ + GROWN));
    }

    /** How many sections the grid holds. */
    public int sections() {
        return sizeX * sizeY * sizeZ;
    }

    /**
     * Has a chunk's sections in the grid read again, keeping their bits until they are, as the chunk arrives with
     * blocks the grid has not read, or leaves.
     */
    public void chunkChanged(int chunkX, int chunkZ) {
        if (!holds(chunkX, leastY, chunkZ)) {
            return;
        }
        for (int sectionY = leastY; sectionY < leastY + sizeY; sectionY++) {
            readAgain(slotOf(chunkX, sectionY, chunkZ));
        }
    }

    /**
     * Reads sections from the level, in the grid's order, while {@code clock} (in nanoseconds) says the budget is not
     * spent, at least one when any waits; once none waits, reads one again, in turn, as a safety net.
     */
    public void update(OcclusionGrid.Sections sections, long budgetNanos, LongSupplier clock) {
        if (waiting() == 0) {
            checked = (checked + 1) % sections();
            readSlot(sections, checked);
            return;
        }
        long deadline = clock.getAsLong() + budgetNanos;
        for (int slot = nextWaiting(0); slot < sections(); slot = nextWaiting(slot + 1)) {
            readSlot(sections, slot);
            if (clock.getAsLong() >= deadline) {
                return;
            }
        }
    }

    /** How many of the grid's sections hold their blocks as read. */
    public int sectionsRead() {
        return sections() - waiting();
    }

    /** How many blocks of the grid stop light, as it holds them now. */
    public int blocksStoppingLight() {
        int count = 0;
        for (int at = 0; at < bytes.capacity(); at += Long.BYTES) {
            count += Long.bitCount(bytes.getLong(at));
        }
        return count;
    }

    @Override
    int slotOf(int sectionX, int sectionY, int sectionZ) {
        if (!holds(sectionX, sectionY, sectionZ)) {
            return -1;
        }
        return ((sectionY - leastY) * sizeZ + sectionZ - leastZ) * sizeX + sectionX - leastX;
    }

    /** The first slot waiting to be read from {@code from} on. */
    private int nextWaiting(int from) {
        int slot = from;
        while (slot < sections() && isRead(slot)) {
            slot++;
        }
        return slot;
    }

    /** Reads the section of a slot from the level. */
    private void readSlot(OcclusionGrid.Sections sections, int slot) {
        readSection(sections, leastX + slot % sizeX, leastY + slot / (sizeX * sizeZ), leastZ + slot / sizeX % sizeZ);
    }

    /** Whether the grid holds that section, by its section coordinates. */
    private boolean holds(int sectionX, int sectionY, int sectionZ) {
        return sectionX >= leastX && sectionX < leastX + sizeX && sectionY >= leastY && sectionY < leastY + sizeY
            && sectionZ >= leastZ && sectionZ < leastZ + sizeZ;
    }

    /** How many sections a stretch of blocks along one axis takes, grown a block each way; 0 when it is empty. */
    private static long sections(int min, int max) {
        return max < min ? 0 : section(max + GROWN) - section(min - GROWN) + 1;
    }

    /** The section a block coordinate falls in. */
    private static int section(int coordinate) {
        return coordinate >> SECTION_SHIFT;
    }
}

package dev.luminel.render;

import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * The blocks of one of Sable's ships that stop light, one bit a block ({@link Occupancy}), at their places in its plot,
 * for the shadows its hull casts: the sections over the box of its blocks grown a block each way, their slots one after
 * another, x fastest, then z, then y, and read in that order ({@link SectionSlots#readSections}).
 */
public final class ShipGrid extends Occupancy {
    /** The most sections a ship's grid takes, 256 KB of slots: as many as a cube of 128 blocks a side takes. */
    public static final int MOST_SECTIONS = 512;
    /** How far the grid reaches beyond the box of the ship's blocks each way, in blocks. */
    private static final int GROWN = 1;

    private final Box box;

    /** The grid's least section, in section coordinates, and its size in sections along each axis. */
    private record Box(int leastX, int leastY, int leastZ, int sizeX, int sizeY, int sizeZ)
        implements SectionSlots.Layout {
        boolean holds(int sectionX, int sectionY, int sectionZ) {
            return sectionX >= leastX && sectionX < leastX + sizeX && sectionY >= leastY && sectionY < leastY + sizeY
                && sectionZ >= leastZ && sectionZ < leastZ + sizeZ;
        }

        @Override
        public int slotOf(int sectionX, int sectionY, int sectionZ) {
            if (!holds(sectionX, sectionY, sectionZ)) {
                return -1;
            }
            return ((sectionY - leastY) * sizeZ + sectionZ - leastZ) * sizeX + sectionX - leastX;
        }

        @Override
        public int sectionsInOrder() {
            return sizeX * sizeY * sizeZ;
        }

        /** The section in slot {@code n}. */
        @Override
        public void sectionInOrder(int n, int[] into) {
            into[0] = leastX + n % sizeX;
            into[1] = leastY + n / (sizeX * sizeZ);
            into[2] = leastZ + n / sizeX % sizeZ;
        }
    }

    private ShipGrid(Box box, BlockShapes shapes, BooleanSupplier roomForShapes) {
        super(box, box.sectionsInOrder(), false, shapes, roomForShapes);
        this.box = box;
    }

    /**
     * The grid for a ship whose blocks fill that box of its plot, its least block's x, y and z and its most's,
     * inclusive, in level blocks, naming blocks' shapes by {@code shapes} while it has room for them; null when the box
     * is empty or would take more than {@link #MOST_SECTIONS} sections.
     */
    public static ShipGrid over(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, BlockShapes shapes,
        BooleanSupplier roomForShapes) {
        long sections = sectionsOver(minX, minY, minZ, maxX, maxY, maxZ);
        if (sections <= 0 || sections > MOST_SECTIONS) {
            return null;
        }
        return new ShipGrid(new Box(section(minX - GROWN), section(minY - GROWN), section(minZ - GROWN),
            (int) sections(minX, maxX), (int) sections(minY, maxY), (int) sections(minZ, maxZ)), shapes, roomForShapes);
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
        return box.holds(section(minX - GROWN), section(minY - GROWN), section(minZ - GROWN))
            && box.holds(section(maxX + GROWN), section(maxY + GROWN), section(maxZ + GROWN));
    }

    /** How many sections the grid holds. */
    public int sections() {
        return box.sectionsInOrder();
    }

    /**
     * Has a chunk's sections in the grid read again, keeping their bits until they are, as the chunk arrives with
     * blocks the grid has not read, or leaves.
     */
    public void chunkChanged(int chunkX, int chunkZ) {
        if (!box.holds(chunkX, box.leastY(), chunkZ)) {
            return;
        }
        for (int sectionY = box.leastY(); sectionY < box.leastY() + box.sizeY(); sectionY++) {
            readAgain(slotOf(chunkX, sectionY, chunkZ));
        }
    }

    /** Reads sections from the level, in slot order, within {@code budgetNanos} by {@code clock}. */
    public void update(OcclusionGrid.Sections sections, long budgetNanos, LongSupplier clock) {
        readSections((sectionX, sectionY, sectionZ) -> readSection(sections, sectionX, sectionY, sectionZ),
            budgetNanos, clock);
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

    /** How many sections a stretch of blocks along one axis takes, grown a block each way; 0 when it is empty. */
    private static long sections(int min, int max) {
        return max < min ? 0 : section(max + GROWN) - section(min - GROWN) + 1;
    }

    /** The section a block coordinate falls in. */
    private static int section(int coordinate) {
        return coordinate >> SECTION_SHIFT;
    }
}

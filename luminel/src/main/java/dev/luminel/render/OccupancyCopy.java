package dev.luminel.render;

/**
 * The sections of a grid between two of them as they stood on the render thread ({@link Occupancy#copyOf}), for a
 * worker working out a volume to read while the grid goes on changing: each section's bits, tints and shapes, none of
 * them changed after. A section the grid did not hold holds no block that stops light.
 */
final class OccupancyCopy implements OccupancyView {
    /** The least section's coordinates and the sections along each axis. */
    private final int fromX;
    private final int fromY;
    private final int fromZ;
    private final int acrossX;
    private final int acrossY;
    private final int acrossZ;
    /** Each section's bits, tints and shapes, x fastest, then z, then y; null for none. */
    private final byte[][] bits;
    private final int[][] tints;
    private final byte[][] shapes;
    private final BlockShapes named;
    private final long changes;

    /** A copy of the sections from the least to the most given, holding none until each is held, at that mark. */
    OccupancyCopy(int fromX, int fromY, int fromZ, int toX, int toY, int toZ, BlockShapes named, long changes) {
        this.fromX = fromX;
        this.fromY = fromY;
        this.fromZ = fromZ;
        acrossX = toX - fromX + 1;
        acrossY = toY - fromY + 1;
        acrossZ = toZ - fromZ + 1;
        bits = new byte[sections()][];
        tints = new int[sections()][];
        shapes = new byte[sections()][];
        this.named = named;
        this.changes = changes;
    }

    /** How many sections it covers, numbered x fastest, then z, then y. */
    int sections() {
        return acrossX * acrossY * acrossZ;
    }

    int sectionX(int section) {
        return fromX + section % acrossX;
    }

    int sectionY(int section) {
        return fromY + section / (acrossX * acrossZ);
    }

    int sectionZ(int section) {
        return fromZ + section / acrossX % acrossZ;
    }

    /** Holds a section's bits, a slot's worth, and its tints and shapes, null for none, none changed after. */
    void hold(int section, byte[] sectionBits, int[] sectionTints, byte[] sectionShapes) {
        bits[section] = sectionBits;
        tints[section] = sectionTints;
        shapes[section] = sectionShapes;
    }

    /** The number of the section holding a block, by its coordinates, or -1 outside the copy. */
    private int sectionOf(int x, int y, int z) {
        int inX = (x >> SectionSlots.SECTION_SHIFT) - fromX;
        int inY = (y >> SectionSlots.SECTION_SHIFT) - fromY;
        int inZ = (z >> SectionSlots.SECTION_SHIFT) - fromZ;
        if (inX < 0 || inY < 0 || inZ < 0 || inX >= acrossX || inY >= acrossY || inZ >= acrossZ) {
            return -1;
        }
        return (inY * acrossZ + inZ) * acrossX + inX;
    }

    @Override
    public int stopsLightRow(int x, int y, int z) {
        int section = sectionOf(x, y, z);
        byte[] held = section < 0 ? null : bits[section];
        if (held == null) {
            return 0;
        }
        int at = SectionSlots.inSection(0, y, z) >> 3;
        return held[at] & 0xFF | (held[at + 1] & 0xFF) << Byte.SIZE;
    }

    @Override
    public int[] tintsOf(int x, int y, int z) {
        int section = sectionOf(x, y, z);
        return section < 0 ? null : tints[section];
    }

    @Override
    public byte[] shapesOf(int x, int y, int z) {
        int section = sectionOf(x, y, z);
        return section < 0 ? null : shapes[section];
    }

    @Override
    public boolean anyTints(int leastX, int leastY, int leastZ, int mostX, int mostY, int mostZ) {
        return anyHeld(tints, leastX, leastY, leastZ, mostX, mostY, mostZ);
    }

    @Override
    public boolean anyShapes(int leastX, int leastY, int leastZ, int mostX, int mostY, int mostZ) {
        return anyHeld(shapes, leastX, leastY, leastZ, mostX, mostY, mostZ);
    }

    /** Whether any section of the copy between two blocks has its entry of {@code bySection}. */
    private boolean anyHeld(Object[] bySection, int leastX, int leastY, int leastZ, int mostX, int mostY, int mostZ) {
        for (int section = 0; section < sections(); section++) {
            if (bySection[section] != null && within(section, leastX, leastY, leastZ, mostX, mostY, mostZ)) {
                return true;
            }
        }
        return false;
    }

    /** Whether a section of the copy lies between two blocks, given by their coordinates. */
    private boolean within(int section, int leastX, int leastY, int leastZ, int mostX, int mostY, int mostZ) {
        int shift = SectionSlots.SECTION_SHIFT;
        return sectionX(section) >= leastX >> shift && sectionX(section) <= mostX >> shift
            && sectionY(section) >= leastY >> shift && sectionY(section) <= mostY >> shift
            && sectionZ(section) >= leastZ >> shift && sectionZ(section) <= mostZ >> shift;
    }

    @Override
    public BlockShapes shapes() {
        return named;
    }

    @Override
    public long changes() {
        return changes;
    }
}

package dev.luminel.api;

/**
 * The blocks between two corner blocks, both included, that a light standing in may stand in for as well as those it
 * lies in ({@link Light#standInBox(BlockBox)}): at most {@link #MAX_SIDE} a side and {@link #MAX_BLOCKS} in all.
 */
public final class BlockBox {
    /** The most blocks a box runs along any axis. */
    public static final int MAX_SIDE = Light.atRunTime(16);
    /** The most blocks a box holds. */
    public static final int MAX_BLOCKS = Light.atRunTime(256);

    private final int minX;
    private final int minY;
    private final int minZ;
    private final int maxX;
    private final int maxY;
    private final int maxZ;

    private BlockBox(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.maxX = maxX;
        this.maxY = maxY;
        this.maxZ = maxZ;
    }

    /**
     * The blocks between two corner blocks, both included, given in either order. A box longer than {@link #MAX_SIDE}
     * along an axis or holding more than {@link #MAX_BLOCKS} stands in for nothing, and the log says so once for the
     * mod.
     */
    public static BlockBox of(int x1, int y1, int z1, int x2, int y2, int z2) {
        return new BlockBox(Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2), Math.max(x1, x2), Math.max(y1, y2),
            Math.max(z1, z2));
    }

    /** The least block's x. */
    public int minX() {
        return minX;
    }

    /** The least block's y. */
    public int minY() {
        return minY;
    }

    /** The least block's z. */
    public int minZ() {
        return minZ;
    }

    /** The most block's x. */
    public int maxX() {
        return maxX;
    }

    /** The most block's y. */
    public int maxY() {
        return maxY;
    }

    /** The most block's z. */
    public int maxZ() {
        return maxZ;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof BlockBox box && minX == box.minX && minY == box.minY && minZ == box.minZ
            && maxX == box.maxX && maxY == box.maxY && maxZ == box.maxZ;
    }

    @Override
    public int hashCode() {
        int hash = Integer.hashCode(minX);
        hash = 31 * hash + Integer.hashCode(minY);
        hash = 31 * hash + Integer.hashCode(minZ);
        hash = 31 * hash + Integer.hashCode(maxX);
        hash = 31 * hash + Integer.hashCode(maxY);
        return 31 * hash + Integer.hashCode(maxZ);
    }

    @Override
    public String toString() {
        return minX + " " + minY + " " + minZ + " to " + maxX + " " + maxY + " " + maxZ;
    }
}

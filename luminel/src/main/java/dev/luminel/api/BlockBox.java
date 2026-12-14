package dev.luminel.api;

/**
 * An inclusive box of blocks for {@link Light#standInBox(BlockBox)}. Use one box to cover all the emitting cells of
 * a sign.
 */
public final class BlockBox {
    /** Maximum length in blocks along any one axis. */
    public static final int MAX_SIDE = Light.atRunTime(16);
    /** Maximum number of blocks in the whole box. */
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
     * Builds a box from opposite corner blocks in either order. Both corners count. A box exceeding
     * {@link #MAX_SIDE} or {@link #MAX_BLOCKS} is ignored for block light replacement and logged once per mod.
     */
    public static BlockBox of(int x1, int y1, int z1, int x2, int y2, int z2) {
        return new BlockBox(Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2), Math.max(x1, x2), Math.max(y1, y2),
            Math.max(z1, z2));
    }

    /** Returns the lowest included X coordinate. */
    public int minX() {
        return minX;
    }

    /** Returns the lowest included Y coordinate. */
    public int minY() {
        return minY;
    }

    /** Returns the lowest included Z coordinate. */
    public int minZ() {
        return minZ;
    }

    /** Returns the highest included X coordinate. */
    public int maxX() {
        return maxX;
    }

    /** Returns the highest included Y coordinate. */
    public int maxY() {
        return maxY;
    }

    /** Returns the highest included Z coordinate. */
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

package dev.luminel.examples;

/** A stand-in for Minecraft's block position, with the members the examples read, named as the game names them. */
class BlockPos {
    private final int x;
    private final int y;
    private final int z;

    public BlockPos(int x, int y, int z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }

    public int getZ() {
        return z;
    }

    /** The position packed into one number, as the game packs it: x and z in 26 bits each, y in 12. */
    public long asLong() {
        return ((long) x & 0x3FFFFFF) << 38 | ((long) z & 0x3FFFFFF) << 12 | (long) y & 0xFFF;
    }
}

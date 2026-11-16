package dev.luminel.backend;

/**
 * Blocks of the level as single numbers, for the sets of blocks the engine and a backend hand each other without a
 * type of the game's: a block's three coordinates packed into a long, x and z in 26 bits each and y in 12, which hold
 * every block a level has.
 */
public final class BlockCells {
    /** No blocks. */
    public static final long[] NONE = {};
    private static final int XZ_BITS = 26;
    private static final int Y_BITS = 12;
    private static final int X_SHIFT = Long.SIZE - XZ_BITS;
    private static final long XZ_MASK = (1L << XZ_BITS) - 1;
    private static final long Y_MASK = (1L << Y_BITS) - 1;

    private BlockCells() {
    }

    /** The block at those coordinates. */
    public static long of(int x, int y, int z) {
        return (long) x << X_SHIFT | (z & XZ_MASK) << Y_BITS | y & Y_MASK;
    }

    public static int x(long block) {
        return (int) (block >> X_SHIFT);
    }

    public static int y(long block) {
        return (int) (block << (Long.SIZE - Y_BITS) >> (Long.SIZE - Y_BITS));
    }

    public static int z(long block) {
        return (int) (block << XZ_BITS >> X_SHIFT);
    }
}

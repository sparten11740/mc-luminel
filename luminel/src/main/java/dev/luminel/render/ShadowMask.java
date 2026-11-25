package dev.luminel.render;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Which of a frame's first {@link #LIGHTS} lights may be shadowed at each block round the camera, a bit a light in a
 * texel a block: the light shader reads one texel a pixel and then reads the entry and the volume only of the lights
 * whose bit is set there, where it would otherwise test every light's clear box. In a room of strips most pixels see
 * every light whole, and a pillar's shadow from one light leaves the others unread.
 *
 * <p>It holds a window of blocks round the camera's, moved in steps as the camera goes, and each light's bits are its
 * plane, marked from its visibility volume ({@link VisibilityVolume#markShadowed}), by a worker in a copy that then
 * takes its place. Its texels are the window's layers along y side by side, {@link #COLUMNS} a row, the first light's
 * bit the lowest of red.
 */
final class ShadowMask {
    /** The most lights it holds a bit for: the bits of an RGBA8 texel. */
    static final int LIGHTS = 32;
    /** The window's size in blocks along each axis. */
    static final int SIZE_X = 64;
    static final int SIZE_Y = 32;
    static final int SIZE_Z = 64;
    /** How many of the window's layers along y lie side by side in a row of its rectangle. */
    static final int COLUMNS = 8;
    /** The rectangle's size in texels. */
    static final int WIDTH = SIZE_X * COLUMNS;
    static final int HEIGHT = SIZE_Z * (SIZE_Y / COLUMNS);
    /** The steps the window moves in, in blocks, across and up: it is laid anew only as the camera passes one. */
    private static final int STEP_ACROSS = 16;
    private static final int STEP_UP = 8;

    private final int[] bits = new int[WIDTH * HEIGHT];
    private final ByteBuffer texels = ByteBuffer.allocateDirect(WIDTH * HEIGHT * Integer.BYTES)
        .order(ByteOrder.LITTLE_ENDIAN);
    /** The window's least block, and whether it has been laid at all. */
    private int originX;
    private int originY;
    private int originZ;
    private boolean laid;
    /** The planes holding any bit, a bit each. */
    private int marked;

    /** The window's least block along x. */
    int originX() {
        return originX;
    }

    int originY() {
        return originY;
    }

    int originZ() {
        return originZ;
    }

    /**
     * Keeps the window round the camera's block, the camera at least {@code (SIZE - STEP) / 2} blocks from each side;
     * true when it moved, every plane then empty.
     */
    boolean follow(int cameraX, int cameraY, int cameraZ) {
        int x = (cameraX & -STEP_ACROSS) - (SIZE_X - STEP_ACROSS) / 2;
        int y = (cameraY & -STEP_UP) - (SIZE_Y - STEP_UP) / 2;
        int z = (cameraZ & -STEP_ACROSS) - (SIZE_Z - STEP_ACROSS) / 2;
        if (laid && x == originX && y == originY && z == originZ) {
            return false;
        }
        originX = x;
        originY = y;
        originZ = z;
        laid = true;
        clear();
        return true;
    }

    /** Takes on another mask's window and planes, as a worker's copy to mark them in. */
    void copyFrom(ShadowMask from) {
        System.arraycopy(from.bits, 0, bits, 0, bits.length);
        originX = from.originX;
        originY = from.originY;
        originZ = from.originZ;
        laid = from.laid;
        marked = from.marked;
    }

    /** Empties every plane. */
    void clear() {
        if (marked != 0) {
            Arrays.fill(bits, 0);
            marked = 0;
        }
    }

    /** Empties a light's plane. */
    void clear(int plane) {
        int bit = 1 << plane;
        if ((marked & bit) == 0) {
            return;
        }
        for (int at = 0; at < bits.length; at++) {
            bits[at] &= ~bit;
        }
        marked &= ~bit;
    }

    /** Sets a light's bit along a row of blocks, from {@code x} on, wherever {@code row} holds other than 0. */
    void mark(int plane, int x, int y, int z, byte[] row, int from, int length) {
        int inY = y - originY;
        int inZ = z - originZ;
        if (inY < 0 || inY >= SIZE_Y || inZ < 0 || inZ >= SIZE_Z) {
            return;
        }
        int rowStart = texel(0, inY, inZ) - originX + x;
        int first = Math.max(0, originX - x);
        int last = Math.min(length, originX + SIZE_X - x);
        int bit = 1 << plane;
        for (int at = first; at < last; at++) {
            if (row[from + at] != 0) {
                bits[rowStart + at] |= bit;
                marked |= bit;
            }
        }
    }

    /** The lights that may be shadowed at a block, a bit each, or every bit for a block outside the window. */
    int at(int x, int y, int z) {
        int inX = x - originX;
        int inY = y - originY;
        int inZ = z - originZ;
        if (inX < 0 || inX >= SIZE_X || inY < 0 || inY >= SIZE_Y || inZ < 0 || inZ >= SIZE_Z) {
            return -1;
        }
        return bits[texel(inX, inY, inZ)];
    }

    /** Where a block of the window lies in the rectangle, its texels counted row by row. */
    private static int texel(int inX, int inY, int inZ) {
        return (inZ + inY / COLUMNS * SIZE_Z) * WIDTH + inY % COLUMNS * SIZE_X + inX;
    }

    /** The rectangle's texels as they stand, its rows one after another. */
    ByteBuffer texels() {
        texels.clear().asIntBuffer().put(bits);
        return texels;
    }
}

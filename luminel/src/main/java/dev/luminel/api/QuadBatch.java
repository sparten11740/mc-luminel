package dev.luminel.api;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * A frame's quads, every mod's in one buffer in the order added, as {@link LitQuads} adds them; Luminel draws them
 * back to front. A quad counts once its fourth corner is in; one left short when a mod's call ends is dropped.
 */
final class QuadBatch {
    /** The most quads a frame draws, every mod's together: 512 KB of corners. */
    static final int MAX_QUADS = 8192;
    /** The bytes of a corner: x, y and z as floats, then red, green, blue and alpha. */
    private static final int CORNER_BYTES = 16;
    /** Where a corner's colour starts, after its three floats. */
    private static final int COLOUR_AT = 3 * Float.BYTES;
    private static final int QUAD_CORNERS = 4;
    private static final int QUAD_BYTES = QUAD_CORNERS * CORNER_BYTES;
    /** The quads the buffer has room for at first; it doubles as it fills. */
    private static final int FIRST_QUADS = 16;
    private static final int OPAQUE = 255;
    private static final ByteBuffer NO_CORNERS = ByteBuffer.allocate(0).asReadOnlyBuffer();

    private final double cameraX;
    private final double cameraY;
    private final double cameraZ;
    /** The thread the frame was made on, the client's main thread in the game. */
    private final Thread thread = Thread.currentThread();
    /** The corners of the quads so far and of the one being added; null until the first corner. */
    private ByteBuffer corners;
    private int quads;
    /** How many corners of the quad being added are in, fewer than four. */
    private int cornersIn;
    /** Whether the quad being added came past the most a frame draws, so its corners are dropped. */
    private boolean dropping;
    /** Whether Luminel has handed the frame to a mod's call, and whether one is running now. */
    private boolean called;
    private boolean inCall;

    QuadBatch(double cameraX, double cameraY, double cameraZ) {
        this.cameraX = cameraX;
        this.cameraY = cameraY;
        this.cameraZ = cameraZ;
    }

    /** Adds a corner as {@link LitQuads#corner} says, its colour premultiplied, its alpha 0 if {@code additive}. */
    boolean corner(double x, double y, double z, int argb, boolean additive) {
        check(x, y, z);
        if (cornersIn == 0) {
            dropping = quads == MAX_QUADS;
        }
        if (!dropping) {
            put(x, y, z, argb, additive);
        }
        cornersIn = (cornersIn + 1) % QUAD_CORNERS;
        if (cornersIn == 0 && !dropping) {
            quads++;
        }
        return !dropping;
    }

    private void check(double x, double y, double z) {
        if (Thread.currentThread() != thread) {
            throw new IllegalStateException("Quads are added on the thread their frame was made on, the client's main"
                + " thread, not " + Thread.currentThread().getName());
        }
        if (called && !inCall) {
            throw new IllegalStateException("Quads are added within the call the frame was handed in, which has"
                + " returned");
        }
        if (!Double.isFinite(x + y + z)) {
            throw new IllegalArgumentException("A corner lies at a place in the world, not " + x + ", " + y + ", " + z);
        }
    }

    private void put(double x, double y, double z, int argb, boolean additive) {
        int at = (quads * QUAD_CORNERS + cornersIn) * CORNER_BYTES;
        if (corners == null || at == corners.capacity()) {
            grow();
        }
        int alpha = argb >>> 24;
        int colour = at + COLOUR_AT;
        corners.putFloat(at, (float) (x - cameraX)).putFloat(at + Float.BYTES, (float) (y - cameraY))
            .putFloat(at + 2 * Float.BYTES, (float) (z - cameraZ))
            .put(colour, premultiplied(argb >> 16, alpha)).put(colour + 1, premultiplied(argb >> 8, alpha))
            .put(colour + 2, premultiplied(argb, alpha)).put(colour + 3, (byte) (additive ? 0 : alpha));
    }

    /** A colour's channel, its low eight bits, times its alpha, rounded. */
    private static byte premultiplied(int channel, int alpha) {
        return (byte) (((channel & OPAQUE) * alpha + OPAQUE / 2) / OPAQUE);
    }

    /** Doubles the buffer's room, in the byte order the GPU reads. */
    private void grow() {
        int room = corners == null ? FIRST_QUADS * QUAD_BYTES : corners.capacity() * 2;
        ByteBuffer grown = ByteBuffer.allocate(room).order(ByteOrder.nativeOrder());
        if (corners != null) {
            grown.put(0, corners, 0, corners.capacity());
        }
        corners = grown;
    }

    /** A mod's call begins: its first corner starts a quad. */
    void beginCall() {
        called = true;
        inCall = true;
        cornersIn = 0;
    }

    /** A mod's call has returned or thrown: a quad it left short is dropped. */
    void endCall() {
        inCall = false;
        cornersIn = 0;
    }

    int quads() {
        return quads;
    }

    /** The whole quads' corners, read-only, in the byte order the GPU reads. */
    ByteBuffer corners() {
        if (corners == null) {
            return NO_CORNERS;
        }
        return corners.asReadOnlyBuffer().order(ByteOrder.nativeOrder()).limit(quads * QUAD_BYTES);
    }
}

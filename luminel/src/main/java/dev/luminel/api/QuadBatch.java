package dev.luminel.api;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * One batch of a frame's quads, every mod's in one buffer in the order added, as {@link LitQuads} adds them; Luminel
 * draws them back to front. A quad counts once its fourth corner is in; one left short when a mod's call ends is
 * dropped, and so is every quad of a call that throws.
 */
final class QuadBatch {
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
    private final QuadBudget budget;
    /** The corners of the quads so far and of the one being added; null until the first corner. */
    private ByteBuffer corners;
    private int quads;
    /** The whole quads before the mod's call now running, which a call that throws goes back to. */
    private int quadsBeforeCall;
    /** How many corners of the quad being added are in, fewer than four. */
    private int cornersIn;
    /** Whether the quad being added came past the most a frame draws, so its corners are dropped. */
    private boolean dropping;

    QuadBatch(QuadBudget budget, double cameraX, double cameraY, double cameraZ) {
        this.budget = budget;
        this.cameraX = cameraX;
        this.cameraY = cameraY;
        this.cameraZ = cameraZ;
    }

    /** Adds a corner as {@link LitQuads#corner} says, its colour premultiplied, its alpha 0 if {@code additive}. */
    boolean corner(double x, double y, double z, int argb, boolean additive) {
        check("in the world", x, y, z);
        return add((float) (x - cameraX), (float) (y - cameraY), (float) (z - cameraZ), argb, additive);
    }

    /** Adds a corner as {@link LitQuads#cornerFromCamera} says, otherwise as {@link #corner}. */
    boolean cornerFromCamera(float dx, float dy, float dz, int argb, boolean additive) {
        check("from the camera", dx, dy, dz);
        return add(dx, dy, dz, argb, additive);
    }

    /** Throws unless a corner may be added now and lies at a finite place, {@code where} saying from what. */
    private void check(String where, double x, double y, double z) {
        budget.check();
        if (!Double.isFinite(x + y + z)) {
            throw new IllegalArgumentException("A corner lies at a place " + where + ", not " + x + ", " + y + ", "
                + z);
        }
    }

    /** Adds a corner at that place from the camera, unless its quad came past the most a frame draws. */
    private boolean add(float dx, float dy, float dz, int argb, boolean additive) {
        if (cornersIn == 0) {
            dropping = !budget.begin();
        }
        if (!dropping) {
            put(dx, dy, dz, argb, additive);
        }
        cornersIn = (cornersIn + 1) % QUAD_CORNERS;
        if (cornersIn == 0 && !dropping) {
            quads++;
            budget.finish();
        }
        return !dropping;
    }

    private void put(float dx, float dy, float dz, int argb, boolean additive) {
        int at = (quads * QUAD_CORNERS + cornersIn) * CORNER_BYTES;
        if (corners == null || at == corners.capacity()) {
            grow();
        }
        int alpha = argb >>> 24;
        int colour = at + COLOUR_AT;
        corners.putFloat(at, dx).putFloat(at + Float.BYTES, dy).putFloat(at + 2 * Float.BYTES, dz)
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

    /** Marks where a mod's call begins, which a call that throws goes back to. */
    void beginCall() {
        quadsBeforeCall = quads;
    }

    /** The mod's call has thrown: every whole quad it added is dropped too. */
    void dropCall() {
        budget.drop(quads - quadsBeforeCall);
        quads = quadsBeforeCall;
    }

    /** A mod's call has returned or thrown: a quad it left short is dropped, the next corner starting one. */
    void endCall() {
        if (cornersIn != 0 && !dropping) {
            budget.abandon();
        }
        cornersIn = 0;
    }

    /** The whole quads' corners, read-only, in the byte order the GPU reads. */
    ByteBuffer corners() {
        if (corners == null) {
            return NO_CORNERS;
        }
        return corners.asReadOnlyBuffer().order(ByteOrder.nativeOrder()).limit(quads * QUAD_BYTES);
    }
}

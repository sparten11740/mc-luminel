package dev.luminel.api;

import dev.luminel.api.engine.EngineSide;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * One batch of a frame's quads, every mod's in one buffer in the order added, as {@link LitQuads} adds them; Luminel
 * draws them back to front. A quad counts once its fourth corner is in; one left short when a mod's call ends is
 * dropped, and so is every quad of a call that throws.
 */
final class QuadBatch {
    /** A corner's layout, as {@link EngineSide#corners} gives it. */
    private static final int CORNER_BYTES = EngineSide.CORNER_BYTES;
    private static final int UV_AT = EngineSide.UV_AT;
    private static final int COLOR_AT = EngineSide.COLOR_AT;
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
    /** The texture each of those quads samples, null for none; as long as the corners have room for. */
    private String[] textures;
    private int quads;
    /** The whole quads before the mod's call now running, which a call that throws goes back to. */
    private int quadsBeforeCall;
    /** How many corners of the quad being added are in, fewer than four. */
    private int cornersIn;
    /** Whether the quad being added came past the most a frame draws, so its corners are dropped. */
    private boolean dropping;
    /** What the first corner of the quad being added was, which its others must be. */
    private Kind quadKind;
    /** How many corners of the quad being added have alpha 0, and whether a whole quad of the call had four. */
    private int clearCorners;
    private boolean clearQuad;

    QuadBatch(QuadBudget budget, double cameraX, double cameraY, double cameraZ) {
        this.budget = budget;
        this.cameraX = cameraX;
        this.cameraY = cameraY;
        this.cameraZ = cameraZ;
    }

    /**
     * Adds a corner as {@link LitQuads#corner} says, at u, v, its color premultiplied, its alpha 0 if the kind adds; a
     * quad's corners are all of one kind.
     */
    boolean corner(double x, double y, double z, float u, float v, int argb, Kind kind) {
        check("in the world", x, y, z, u, v, kind);
        return add((float) (x - cameraX), (float) (y - cameraY), (float) (z - cameraZ), u, v, argb, kind);
    }

    /** Adds a corner as {@link LitQuads#cornerFromCamera} says, otherwise as {@link #corner}. */
    boolean cornerFromCamera(float dx, float dy, float dz, float u, float v, int argb, Kind kind) {
        check("from the camera", dx, dy, dz, u, v, kind);
        return add(dx, dy, dz, u, v, argb, kind);
    }

    /** What the corners one view adds share: whether they add, and the texture they sample, null for none. */
    record Kind(boolean additive, String texture) {
        @Override
        public String toString() {
            return (additive ? "added" : "blended") + (texture == null ? ", untextured" : ", sampling " + texture);
        }
    }

    /**
     * Throws unless a corner may be added now, is of its quad's kind and lies at a finite place, {@code where} saying
     * from what, and a finite u and v.
     */
    private void check(String where, double x, double y, double z, float u, float v, Kind kind) {
        budget.check();
        if (cornersIn != 0 && !kind.equals(quadKind)) {
            throw new IllegalStateException("A quad's corners all add or all blend, and share one texture or none: it"
                + " was begun " + quadKind + ", not " + kind);
        }
        if (!Double.isFinite(x + y + z)) {
            throw new IllegalArgumentException("A corner lies at a place " + where + ", not " + x + ", " + y + ", "
                + z);
        }
        if (!Float.isFinite(u) || !Float.isFinite(v)) {
            throw new IllegalArgumentException("A corner samples its texture at a finite u and v, not " + u + ", " + v);
        }
    }

    /** Adds a corner at that place from the camera, unless its quad came past the most a frame draws. */
    private boolean add(float dx, float dy, float dz, float u, float v, int argb, Kind kind) {
        if (cornersIn == 0) {
            dropping = !budget.begin();
            clearCorners = 0;
            quadKind = kind;
        }
        if (!dropping) {
            put(dx, dy, dz, u, v, argb, kind);
        }
        clearCorners += argb >>> 24 == 0 ? 1 : 0;
        cornersIn = (cornersIn + 1) % QUAD_CORNERS;
        if (cornersIn == 0 && !dropping) {
            quads++;
            budget.finish();
            clearQuad |= clearCorners == QUAD_CORNERS;
        }
        return !dropping;
    }

    private void put(float dx, float dy, float dz, float u, float v, int argb, Kind kind) {
        int at = (quads * QUAD_CORNERS + cornersIn) * CORNER_BYTES;
        if (corners == null || at == corners.capacity()) {
            grow();
        }
        if (cornersIn == 0) {
            textures[quads] = kind.texture();
        }
        int alpha = argb >>> 24;
        int color = at + COLOR_AT;
        corners.putFloat(at, dx).putFloat(at + Float.BYTES, dy).putFloat(at + 2 * Float.BYTES, dz)
            .putFloat(at + UV_AT, u).putFloat(at + UV_AT + Float.BYTES, v)
            .put(color, premultiplied(argb >> 16, alpha)).put(color + 1, premultiplied(argb >> 8, alpha))
            .put(color + 2, premultiplied(argb, alpha)).put(color + 3, (byte) (kind.additive() ? 0 : alpha));
    }

    /** A color's channel, its low eight bits, times its alpha, rounded. */
    private static byte premultiplied(int channel, int alpha) {
        return (byte) (((channel & OPAQUE) * alpha + OPAQUE / 2) / OPAQUE);
    }

    /** Doubles the buffer's room, in the byte order the GPU reads, and the textures' with it. */
    private void grow() {
        int room = corners == null ? FIRST_QUADS * QUAD_BYTES : corners.capacity() * 2;
        ByteBuffer grown = ByteBuffer.allocate(room).order(ByteOrder.nativeOrder());
        if (corners != null) {
            grown.put(0, corners, 0, corners.capacity());
        }
        corners = grown;
        textures = textures == null ? new String[room / QUAD_BYTES] : Arrays.copyOf(textures, room / QUAD_BYTES);
    }

    /** Marks where a mod's call begins, which a call that throws goes back to. */
    void beginCall() {
        quadsBeforeCall = quads;
        clearQuad = false;
    }

    /** Whether the mod's call now ending added a whole quad whose four corners have alpha 0, which draws nothing. */
    boolean clearQuadInCall() {
        return clearQuad;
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

    /** The texture each whole quad samples, in the corners' order, null for none. */
    List<String> textures() {
        if (quads == 0) {
            return List.of();
        }
        return Collections.unmodifiableList(Arrays.asList(Arrays.copyOf(textures, quads)));
    }
}

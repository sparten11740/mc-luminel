package dev.luminel.api;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Colored quads a mod draws over Luminel's light, from {@link LitFrame#beforeTranslucents},
 * {@link LitFrame#additiveBeforeTranslucents} or {@link LitFrame#afterTranslucents}: untextured unless added through
 * {@link #textured}, their corners' colors blended across them, never shaded by Luminel's light or the game's, seen
 * from both sides, hidden behind nearer blocks and faded by the game's fog. A quad may lie exactly on a block's face:
 * Luminel draws each corner a hair nearer along its view ray, by two steps of a 24-bit depth at its distance d,
 * 2^-23 / 0.05 d² blocks (0.05 being the game's near plane), at most a 32nd of a block, so a quad less than that behind
 * a surface may show through it far off. The pull's two numbers are part of this class's contract; they change only in
 * a new version whose guide says so.
 *
 * <p>Luminel draws every mod's together once each has been called, back to front; past the room a call has
 * ({@link #room}), the last added are dropped, so a mod adds first those it most wants. A frame's
 * {@code beforeTranslucents} and {@code additiveBeforeTranslucents} hold the same quads; its {@code afterTranslucents}
 * hold their own.
 */
public final class LitQuads {
    /** The most quads a frame draws, every mod's together, every batch counted as one. */
    public static final int MAX_QUADS = Light.atRunTime(QuadBudget.MAX_QUADS);
    /** A texture's id: a namespace, a colon and a path of segments, none empty, "." or "..". */
    private static final Pattern TEXTURE = Pattern.compile(
        "[a-z0-9_.-]+:(?!\\.{1,2}(/|$))[a-z0-9_.-]+(/(?!\\.{1,2}(/|$))[a-z0-9_.-]+)*");

    private final QuadBudget budget;
    private final QuadBatch batch;
    private final boolean additive;
    private final QuadBatch.Kind untextured;

    LitQuads(QuadBudget budget, QuadBatch batch, boolean additive) {
        this.budget = budget;
        this.batch = batch;
        this.additive = additive;
        untextured = new QuadBatch.Kind(additive, null);
    }

    /**
     * The next corner of a quad, four to a quad in order round it, at a place in the world, in a color, aarrggbb,
     * blended between corners. False once the call it is added in has no room left ({@link #room}), and the quad is
     * dropped: a frame draws at most {@link #MAX_QUADS} quads, every mod's together, and Luminel may share them out
     * between mods' drawings. A quad takes its room with its first corner, so its other three follow that one. A quad
     * left short of four corners when the call returns is not drawn, nor is any quad of a call that throws. One whose
     * four corners have alpha 0 draws nothing, and the log says so once for the drawing's class. A quad is four corners
     * in a row within one batch: {@code beforeTranslucents} and {@code additiveBeforeTranslucents} share one, and
     * {@code afterTranslucents} has its own; a quad spread across batches is not caught, and may be dropped or joined
     * with another's corners. Throws IllegalStateException off the client's main thread, once the call the frame was
     * handed in has returned, or for a corner whose texture, or whether it adds, differs from that of its quad's first
     * corner in the same batch; a place not finite is refused.
     */
    public boolean corner(double x, double y, double z, int argb) {
        return batch.corner(x, y, z, 0F, 0F, argb, untextured);
    }

    /**
     * The next corner as {@link #corner} takes it, but given from the frame's camera along the world's axes, east, up
     * and south in blocks: its place in the world less {@link LitFrame#cameraX()} and the others, as a mod's renderer
     * holds its geometry. A quad may mix corners of both. Throws and refuses as {@code corner} does.
     */
    public boolean cornerFromCamera(float dx, float dy, float dz, int argb) {
        return batch.cornerFromCamera(dx, dy, dz, 0F, 0F, argb, untextured);
    }

    /**
     * Quads sampling the texture with that id, added among these in the order added and drawn as they are, sharing
     * their room. The id is {@code namespace:path}, the namespace of a-z, 0-9, _, . and -, the path of those and /,
     * with no segment empty, "." or ".."; any other is refused. It names a texture the game's texture manager holds,
     * as a mod registers its own, or one in a resource pack, such as {@code "minecraft:textures/block/glowstone.png"},
     * loaded then. Luminel looks it up each frame, so a mod may register or release its texture at any time, on the
     * render thread. Quads naming one found in neither draw nothing, and the log says so. Each change of texture in
     * the order drawn costs a draw call, so few textures draw fastest. Throws as {@link #corner} does.
     */
    @CheckReturnValue
    public TexturedQuads textured(String texture) {
        if (texture == null || !TEXTURE.matcher(texture).matches()) {
            throw new IllegalArgumentException("A texture's id is namespace:path, of a-z, 0-9, _, . and -, the path"
                + " also / between segments, none empty, \".\" or \"..\", not " + texture);
        }
        budget.check();
        return new TexturedQuads(batch, new QuadBatch.Kind(additive, texture));
    }

    /**
     * Whether that many more whole quads fit in this call, its batches' together, a quad begun counting as taken: ask
     * before a shape of several quads to draw all of it or none; no quads or fewer always fit. Throws as
     * {@link #corner} does.
     */
    public boolean room(int quads) {
        budget.check();
        return quads <= 0 || budget.room(quads);
    }

    /** The whole quads the frame holds so far, every mod's and batch's: what {@link #MAX_QUADS} caps. */
    public int size() {
        return budget.quads();
    }

    /** The corners of these quads as added, for Luminel's side ({@link dev.luminel.api.engine.EngineSide#corners}). */
    ByteBuffer corners() {
        return batch.corners();
    }

    /** The texture each of these quads samples, for Luminel's side; null for none. */
    List<String> textures() {
        return batch.textures();
    }
}

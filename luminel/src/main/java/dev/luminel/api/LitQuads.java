package dev.luminel.api;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Colored quads for a {@link LitFrame}. Send four corners in order around each face. Quads draw from both sides with
 * fog and depth testing. Luminel pulls them toward the camera by up to 1/32 of a block to prevent flicker on a
 * surface. A quad just behind a surface can show through by that much.
 *
 * <p>Keep each quad in one batch. The two early blend modes share a batch and the late pass has its own. Switching
 * batches mid-quad can leave incomplete faces or join unrelated corners. Each batch sorts all mods' quads back to
 * front by center. Submit the most important shapes first and check {@link #room} before starting each one.
 */
public final class LitQuads {
    /** Maximum quads in a frame across all drawings and batches. One callback can have less room. */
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
     * Adds a world-space corner in blocks with straight alpha in {@code 0xAARRGGBB} order. Colors interpolate
     * between corners. The first corner claims the quad's slot. Returns false if the quad cannot fit.
     *
     * <p>Returning with an incomplete quad drops it. Throwing drops the drawing's quads for this frame. A quad with
     * four zero alphas takes a slot, draws nothing and triggers a warning once per drawing class.
     *
     * @throws IllegalStateException on another thread, outside the drawing callback or if the texture or blend mode
     * changes within a quad in this batch
     * @throws IllegalArgumentException for non-finite coordinates
     */
    public boolean corner(double x, double y, double z, int argb) {
        return batch.corner(x, y, z, 0F, 0F, argb, untextured);
    }

    /**
     * Adds a corner relative to the camera in blocks along world axes (east, up, south). You can mix these with
     * world coordinates. Returns and throws as {@link #corner} does.
     */
    public boolean cornerFromCamera(float dx, float dy, float dz, int argb) {
        return batch.cornerFromCamera(dx, dy, dz, 0F, 0F, argb, untextured);
    }

    /**
     * Selects a texture in the same batch and budget. Use a game texture ID such as
     * {@code minecraft:textures/block/glowstone.png}. A namespace accepts lowercase ASCII letters, digits,
     * underscores, dots and hyphens. The path also accepts slashes between segments. Empty segments, {@code .} and
     * {@code ..} are invalid.
     *
     * <p>Each frame Luminel looks in the texture manager and resource packs. Register or release dynamic textures on
     * the render thread. A missing texture is logged and its quads are skipped. Each texture switch in sorted order
     * costs a draw call.
     *
     * @throws IllegalArgumentException for a null or invalid ID
     * @throws IllegalStateException on another thread or outside the drawing callback
     */
    @CheckReturnValue
    public TexturedQuads textured(String texture) {
        String checked = checkedTexture(texture);
        budget.check();
        return new TexturedQuads(batch, new QuadBatch.Kind(additive, checked));
    }

    /** A texture's id as given, refused unless it is one. */
    static String checkedTexture(String texture) {
        if (texture == null || !TEXTURE.matcher(texture).matches()) {
            throw new IllegalArgumentException("A texture's id is namespace:path, of a-z, 0-9, _, . and -, the path"
                + " also / between segments, none empty, \".\" or \"..\", not " + texture);
        }
        return texture;
    }

    /**
     * Whether this drawing can begin that many more quads across its batches. A partial quad already occupies a
     * slot. Zero and negative counts always fit. Checking reserves nothing. Call on the frame's thread inside the
     * drawing or an {@link IllegalStateException} is thrown.
     */
    public boolean room(int quads) {
        budget.check();
        return quads <= 0 || budget.room(quads);
    }

    /** Returns the number of complete quads submitted so far across all drawings and batches in this frame. */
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

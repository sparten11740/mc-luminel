package dev.luminel.api;

/**
 * Quads using one texture selected by {@link LitQuads#textured}. The texture multiplies the interpolated corner
 * color. Supply straight alpha for both. Luminel filters linearly with premultiplied alpha, clamps at the edges and
 * uses no mipmaps. Fully transparent texels contribute no color.
 */
public final class TexturedQuads {
    private final QuadBatch batch;
    private final QuadBatch.Kind kind;

    TexturedQuads(QuadBatch batch, QuadBatch.Kind kind) {
        this.batch = batch;
        this.kind = kind;
    }

    /**
     * Adds a world-space corner. Measure texture coordinates from the top left, with {@code u} increasing right and
     * {@code v} down from 0 to 1. Use one texture for all four corners. Returns and throws as
     * {@link LitQuads#corner} does. Texture coordinates must also be finite.
     */
    public boolean corner(double x, double y, double z, float u, float v, int argb) {
        return batch.corner(x, y, z, u, v, argb, kind);
    }

    /** Adds the same textured corner using camera-relative position as in {@link LitQuads#cornerFromCamera}. */
    public boolean cornerFromCamera(float dx, float dy, float dz, float u, float v, int argb) {
        return batch.cornerFromCamera(dx, dy, dz, u, v, argb, kind);
    }
}

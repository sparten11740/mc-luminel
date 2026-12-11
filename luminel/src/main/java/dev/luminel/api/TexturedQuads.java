package dev.luminel.api;

/**
 * Quads sampling one texture, from {@link LitQuads#textured}: added among that one's quads and drawn as they are, each
 * texel times the color its corners blend to. The texture is sampled linearly, without mipmaps, its edge texels held
 * past its edges. Texels are straight alpha, as a corner's {@code argb} is, and filtered as premultiplied, so a clear
 * texel adds nothing whatever its color.
 */
public final class TexturedQuads {
    private final QuadBatch batch;
    private final QuadBatch.Kind kind;

    TexturedQuads(QuadBatch batch, QuadBatch.Kind kind) {
        this.batch = batch;
        this.kind = kind;
    }

    /**
     * The next corner of a quad as {@link LitQuads#corner} takes it, at {@code u} across the texture and {@code v} down
     * it, 0 to 1 from its top left; a quad's corners all sample one texture. Throws as {@code corner} does, and refuses
     * a u or v not finite as it does a place.
     */
    public boolean corner(double x, double y, double z, float u, float v, int argb) {
        return batch.corner(x, y, z, u, v, argb, kind);
    }

    /** The next corner as {@link #corner} takes it, but given from the camera as {@link LitQuads#cornerFromCamera}. */
    public boolean cornerFromCamera(float dx, float dy, float dz, float u, float v, int argb) {
        return batch.cornerFromCamera(dx, dy, dz, u, v, argb, kind);
    }
}

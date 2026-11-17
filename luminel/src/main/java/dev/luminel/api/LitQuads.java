package dev.luminel.api;

import java.nio.ByteBuffer;

/**
 * Coloured quads a mod draws over Luminel's light, from {@link LitFrame#quads} or {@link LitFrame#additiveQuads}:
 * flat, unlit, untextured, seen from both sides, hidden behind what the world shows nearer and faded by the game's
 * fog. Luminel draws every mod's together once each has been called, back to front; past {@link #max()} the last
 * added are dropped, so a mod adds first those it most wants. Both of a frame's hold the same quads, so a quad's
 * corners may come from either.
 */
public final class LitQuads {
    private final QuadBatch batch;
    private final boolean additive;

    LitQuads(QuadBatch batch, boolean additive) {
        this.batch = batch;
        this.additive = additive;
    }

    /**
     * The next corner of a quad, four to a quad in order round it, at a place in the world, in a colour, aarrggbb,
     * blended between corners. False once the frame holds {@link #max()} quads, and the quad is dropped. A quad left
     * short of four corners when the call returns is not drawn. Throws IllegalStateException off the client's main
     * thread, or once the call the frame was handed in has returned.
     */
    public boolean corner(double x, double y, double z, int argb) {
        return batch.corner(x, y, z, argb, additive);
    }

    /** The most quads a frame draws, every mod's together. Read at run time. */
    public static int max() {
        return QuadBatch.MAX_QUADS;
    }

    /** The whole quads the frame holds so far, every mod's. */
    public int size() {
        return batch.quads();
    }

    /**
     * Luminel's side and a mod's tests: the whole quads' corners as added, read-only, 16 bytes each in the machine's
     * byte order: x, y, z from the camera as floats, then red, green, blue and alpha as bytes, the colour times its
     * alpha, the alpha 0 for a quad that adds.
     */
    public ByteBuffer corners() {
        return batch.corners();
    }
}

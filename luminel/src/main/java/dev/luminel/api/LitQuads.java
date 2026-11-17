package dev.luminel.api;

import java.nio.ByteBuffer;

/**
 * Coloured quads a mod draws over Luminel's light, from {@link LitFrame#quads}, {@link LitFrame#additiveQuads} or
 * {@link LitFrame#overlayQuads}: untextured, their corners' colours blended across them, never shaded by Luminel's
 * light or the game's, seen from both sides, hidden behind what the world shows nearer and faded by the game's fog.
 * Luminel draws every mod's together once each has been called, back to front; past {@link #max()} the last added are
 * dropped, so a mod adds first those it most wants. A frame's {@code quads} and {@code additiveQuads} hold the same
 * quads, so a quad's corners may come from either; its {@code overlayQuads} hold their own.
 */
public final class LitQuads {
    private final QuadBudget budget;
    private final QuadBatch batch;
    private final boolean additive;

    LitQuads(QuadBudget budget, QuadBatch batch, boolean additive) {
        this.budget = budget;
        this.batch = batch;
        this.additive = additive;
    }

    /**
     * The next corner of a quad, four to a quad in order round it, at a place in the world, in a colour, aarrggbb,
     * blended between corners. False once the frame holds {@link #max()} quads, and the quad is dropped; a quad takes
     * its room with its first corner, so its other three follow that one. A quad left short of four corners when the
     * call returns is not drawn, nor is any quad of a call that throws. Throws IllegalStateException off the client's
     * main thread, or once the call the frame was handed in has returned.
     */
    public boolean corner(double x, double y, double z, int argb) {
        return batch.corner(x, y, z, argb, additive);
    }

    /**
     * Whether that many more whole quads fit in the frame, every mod's and batch's together, a quad begun counting as
     * taken: ask before a shape of several quads to draw all of it or none. Throws as {@link #corner} does.
     */
    public boolean room(int quads) {
        if (quads < 0) {
            throw new IllegalArgumentException("Room is asked for no quads or more, not " + quads);
        }
        budget.check();
        return budget.room(quads);
    }

    /**
     * The most quads a frame draws, every mod's together, {@code quads}, {@code additiveQuads} and
     * {@code overlayQuads} counted as one. Read at run time.
     */
    public static int max() {
        return QuadBudget.MAX_QUADS;
    }

    /** The whole quads the frame holds so far, every mod's, its overlay quads among them: what {@link #max()} caps. */
    public int size() {
        return budget.quads();
    }

    /**
     * Luminel's side: the corners of these quads as added ({@code overlayQuads} its own, the other two the same),
     * whole quads only, read-only, 16 bytes each in the machine's byte order: x, y, z from the camera as floats, then
     * red, green, blue and alpha as bytes, the colour times its alpha, the alpha 0 for a quad that adds. A mod's test
     * reads them through the test kit's {@code TestLuminel.corners}.
     */
    public ByteBuffer corners() {
        return batch.corners();
    }
}

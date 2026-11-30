package dev.luminel.api;

import java.nio.ByteBuffer;

/**
 * Coloured quads a mod draws over Luminel's light, from {@link LitFrame#beforeTranslucents},
 * {@link LitFrame#additiveBeforeTranslucents} or {@link LitFrame#afterTranslucents}: untextured, their corners' colours
 * blended across them, never shaded by Luminel's light or the game's, seen from both sides, hidden behind nearer blocks
 * and faded by the game's fog. A quad may lie exactly on a block's face: Luminel draws each corner a hair nearer along
 * its view ray, by two steps of a 24-bit depth at its distance d, 2^-23 / 0.05 d² blocks (0.05 being the game's near
 * plane, which the pull assumes; 0.0001 blocks at 5, 0.009 at 60), at most a 32nd of a block (from about 114 blocks),
 * so a quad less than that behind a surface may show through it far off (one 0.01 behind a wall did from 60 blocks). On
 * a 24-bit depth, as on Minecraft 1.21, past about 114 blocks four steps no longer fit in a 16th, so no pull both wins
 * a tie with a face and stays under a cover that thick; the 32nd favours the glow, and a quad under a carpet seen
 * square-on showed 3% through it at 115 blocks and 24 to 61% at 180 (none at 15 degrees, nor on 26.3 as played). The
 * pull's two numbers are part of this class's contract, so a mod drawing its own quads where Luminel draws none may
 * pull them alike; they change only in a new version whose guide says so.
 * Luminel draws every mod's together once each has been called, back to front; past {@link #max()} the last added are
 * dropped, so a mod adds first those it most wants. A frame's {@code beforeTranslucents} and
 * {@code additiveBeforeTranslucents} hold the same quads, so a quad's corners may come from either; its
 * {@code afterTranslucents} hold their own.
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
     * main thread, or once the call the frame was handed in has returned; a place not finite is refused.
     */
    public boolean corner(double x, double y, double z, int argb) {
        return batch.corner(x, y, z, argb, additive);
    }

    /**
     * The next corner as {@link #corner} takes it, but given from the frame's camera along the world's axes, east, up
     * and south in blocks: its place in the world less {@link LitFrame#cameraX()} and the others, as a mod's renderer
     * holds its geometry. A quad may mix corners of both. Throws and refuses as {@code corner} does. From
     * 0.1.0-alpha.16: a mod calling it needs that Luminel or newer.
     */
    public boolean cornerFromCamera(float dx, float dy, float dz, int argb) {
        return batch.cornerFromCamera(dx, dy, dz, argb, additive);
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
     * The most quads a frame draws, every mod's together, every batch counted as one. Read at run time.
     */
    public static int max() {
        return QuadBudget.MAX_QUADS;
    }

    /** The whole quads the frame holds so far, every mod's and batch's: what {@link #max()} caps. */
    public int size() {
        return budget.quads();
    }

    /**
     * Luminel's side: the corners of these quads as added ({@code afterTranslucents} its own, the other two the same),
     * whole quads only, read-only, 16 bytes each in the machine's byte order: x, y, z from the camera as floats, then
     * red, green, blue and alpha as bytes, the colour times its alpha, the alpha 0 for a quad that adds. A mod's test
     * reads them through the test kit's {@code TestLuminel.cornersBeforeTranslucents} and
     * {@code cornersAfterTranslucents}.
     */
    public ByteBuffer corners() {
        return batch.corners();
    }
}

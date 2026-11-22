package dev.luminel.render;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Mods' quads drawn a hair nearer than they lie: each corner sent to the GPU pulled toward the camera along its own
 * view ray, by two steps of a 24-bit depth at its distance up to a 32nd of a block, so that a quad lying exactly on a
 * block's face wins the depth test against it on every version's depth while it shows where it did on the screen.
 * Within the 32nd's distance d² is convex, so a triangle's pull between its corners is at least k d² of each place in
 * it, and over-pull is at most its farthest corner's; a quad hundreds of blocks long reaching past that distance may be
 * pulled less between. Past it, on a 24-bit depth, four steps no longer fit in a 16th, so no pull both wins a tie with
 * a face and stays under a cover that thick: the 32nd favours the glow over a thin cover seen square-on far off. The
 * sort back to front and the quads mods and tests read keep their places; the game's fog on a quad takes the pulled
 * one, a 32nd nearer at most.
 */
final class QuadDepthPull {
    /**
     * The near plane of the game's projection, in blocks, the same on every version Luminel runs on; a mod moving it
     * changes the depth's step, which the pull does not follow.
     */
    static final double NEAR = 0.05;
    /**
     * How far a corner is pulled per block of its distance squared, in blocks: two steps of a 24-bit depth under a
     * standard projection, which steps every 2^-24 d² / NEAR blocks at a distance d (and from 26.2 the game's
     * reversed depth loses as much where the driver cannot keep it at zero to one): 2^-23 / 0.05, 2.38e-6.
     */
    static final double PER_DISTANCE_SQUARED = Math.scalb(1.0, -23) / NEAR;
    /** The most a corner is pulled, in blocks: a 32nd, reached at about 115 blocks, so a quad under a 16th stays. */
    static final double MOST = 1.0 / 32;
    /** A corner's bytes as {@code LitQuads.corners} gives them: x, y and z from the camera as floats, then colour. */
    private static final int CORNER_BYTES = 16;
    /** Where a corner's colour starts in its bytes, which are copied as they lie. */
    private static final int COLOUR = 3 * Float.BYTES;
    private static final int QUAD_CORNERS = 4;

    /** The quads pulled; grown as a frame holds more. */
    private ByteBuffer pulled = ByteBuffer.allocate(0);

    /**
     * The first {@code quads} quads of {@code corners}, from its position, each corner pulled; reused next call. The
     * corners are read in the machine's order, as written, whatever order the buffer handed in reads in.
     */
    ByteBuffer pulled(ByteBuffer corners, int quads) {
        int bytes = quads * QUAD_CORNERS * CORNER_BYTES;
        if (pulled.capacity() < bytes) {
            pulled = ByteBuffer.allocate(Math.max(bytes, pulled.capacity() * 2)).order(ByteOrder.nativeOrder());
        }
        ByteBuffer source = corners.duplicate().order(ByteOrder.nativeOrder());
        int from = source.position();
        for (int at = 0; at < bytes; at += CORNER_BYTES) {
            float x = source.getFloat(from + at);
            float y = source.getFloat(from + at + Float.BYTES);
            float z = source.getFloat(from + at + 2 * Float.BYTES);
            float keep = (float) kept(x, y, z);
            pulled.putFloat(at, x * keep).putFloat(at + Float.BYTES, y * keep).putFloat(at + 2 * Float.BYTES, z * keep)
                .put(at + COLOUR, source, from + at + COLOUR, CORNER_BYTES - COLOUR);
        }
        return pulled.asReadOnlyBuffer().order(ByteOrder.nativeOrder()).limit(bytes);
    }

    /** How far a corner at that distance from the camera is pulled toward it, in blocks. */
    static double pull(double distance) {
        return Math.min(PER_DISTANCE_SQUARED * distance * distance, MOST);
    }

    /** The share of its distance from the camera a corner keeps once pulled. */
    static double kept(double x, double y, double z) {
        double distance = Math.sqrt(x * x + y * y + z * z);
        return distance > 0 ? 1.0 - pull(distance) / distance : 1.0;
    }
}

package dev.luminel.render;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Mods' quads put back to front by how far their middles lie from the camera, as blended quads that write no depth
 * show right only so; a quad's four corners stay together, and quads as far off keep the order added.
 */
final class QuadOrder {
    /** A corner's bytes as {@code LitQuads.corners} gives them: x, y and z from the camera as floats, then colour. */
    private static final int CORNER_BYTES = 16;
    private static final int QUAD_CORNERS = 4;
    private static final int QUAD_BYTES = QUAD_CORNERS * CORNER_BYTES;
    /** The bits of a key's distance each pass of the sort orders by, and how many values they hold. */
    private static final int DIGIT_BITS = 11;
    private static final int DIGITS = 1 << DIGIT_BITS;

    /** Each quad's distance, inverted so that the farthest sorts first, over its index; grown as a frame holds more. */
    private long[] keys = new long[0];
    /** The keys between the sort's passes. */
    private long[] passed = new long[0];
    /** Where each digit's keys go in a pass. */
    private final int[] starts = new int[DIGITS];
    /** The quads back to front. */
    private ByteBuffer sorted = ByteBuffer.allocate(0);

    /**
     * The first {@code quads} quads of {@code corners}, from its start, back to front; reused by the next call. The
     * corners are read in the machine's order, as written, whatever order the buffer handed in reads in.
     */
    ByteBuffer backToFront(ByteBuffer corners, int quads) {
        if (quads < 2) {
            return corners;
        }
        ByteBuffer source = corners.duplicate().order(ByteOrder.nativeOrder());
        if (keys.length < quads) {
            keys = new long[Math.max(quads, keys.length * 2)];
            passed = new long[keys.length];
            sorted = ByteBuffer.allocate(keys.length * QUAD_BYTES).order(ByteOrder.nativeOrder());
        }
        for (int quad = 0; quad < quads; quad++) {
            int farness = Float.floatToIntBits(middleDistanceSquared(source, quad));
            keys[quad] = (long) (Integer.MAX_VALUE - farness) << Integer.SIZE | quad;
        }
        long[] ordered = sortedByDistance(quads);
        for (int at = 0; at < quads; at++) {
            sorted.put(at * QUAD_BYTES, source, (int) ordered[at] * QUAD_BYTES, QUAD_BYTES);
        }
        return sorted.asReadOnlyBuffer().order(ByteOrder.nativeOrder()).limit(quads * QUAD_BYTES);
    }

    /**
     * The keys sorted by their distances alone, a pass a digit from the lowest, each keeping the order it was handed:
     * the same cost whatever order the quads came in.
     */
    private long[] sortedByDistance(int quads) {
        long[] from = keys;
        long[] to = passed;
        for (int shift = Integer.SIZE; shift < Long.SIZE; shift += DIGIT_BITS) {
            countStarts(from, quads, shift);
            for (int at = 0; at < quads; at++) {
                to[starts[digit(from[at], shift)]++] = from[at];
            }
            long[] next = to;
            to = from;
            from = next;
        }
        return from;
    }

    /** Counts the keys of each digit, then turns the counts into where each digit's keys start. */
    private void countStarts(long[] from, int quads, int shift) {
        Arrays.fill(starts, 0);
        for (int at = 0; at < quads; at++) {
            starts[digit(from[at], shift)]++;
        }
        int start = 0;
        for (int digit = 0; digit < DIGITS; digit++) {
            int count = starts[digit];
            starts[digit] = start;
            start += count;
        }
    }

    /** The digit of a key a pass from {@code shift} orders by. */
    private static int digit(long key, int shift) {
        return (int) (key >>> shift) & (DIGITS - 1);
    }

    /** The square of how far the quad's middle lies from the camera, times 16, which keeps the order. */
    private static float middleDistanceSquared(ByteBuffer corners, int quad) {
        float x = 0;
        float y = 0;
        float z = 0;
        for (int at = quad * QUAD_BYTES; at < (quad + 1) * QUAD_BYTES; at += CORNER_BYTES) {
            x += corners.getFloat(at);
            y += corners.getFloat(at + Float.BYTES);
            z += corners.getFloat(at + 2 * Float.BYTES);
        }
        return x * x + y * y + z * z;
    }
}

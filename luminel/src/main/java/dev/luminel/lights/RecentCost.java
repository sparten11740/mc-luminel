package dev.luminel.lights;

import java.util.Locale;

/** What some work done each frame cost of late, for the status: the average and longest of the last frames. */
public final class RecentCost {
    /** How many frames the average is taken over unless a user asks for another number. */
    private static final int FRAMES = 240;
    private static final double NANOS_PER_MILLI = 1_000_000.0;

    /** The last frames' times in nanoseconds, round a ring, the next to be written at {@link #next}. */
    private final long[] nanos;
    private int next;
    /** How many frames are timed, at most the ring's length. */
    private int frames;

    /** The cost of the last 240 frames. */
    public RecentCost() {
        this(FRAMES);
    }

    /** The cost of the last {@code frames} frames. */
    public RecentCost(int frames) {
        nanos = new long[frames];
    }

    /** Counts one frame's work, which took that many nanoseconds, forgetting the oldest beyond the ring. */
    public void add(long frameNanos) {
        nanos[next] = frameNanos;
        next = (next + 1) % nanos.length;
        frames = Math.min(frames + 1, nanos.length);
    }

    /** Adds work done later in the last frame counted, as an upload after the frame's reading. */
    public void addToLast(long moreNanos) {
        if (frames > 0) {
            nanos[(next + nanos.length - 1) % nanos.length] += moreNanos;
        }
    }

    /** Forgets every frame timed. */
    public void clear() {
        next = 0;
        frames = 0;
    }

    /** How many frames are timed, at most as many as the cost is taken over. */
    public int frames() {
        return frames;
    }

    /** The average time a frame took, in milliseconds; 0 while none is timed. */
    public double averageMillis() {
        long sum = 0;
        for (int at = 0; at < frames; at++) {
            sum += nanos[at];
        }
        return frames == 0 ? 0 : sum / NANOS_PER_MILLI / frames;
    }

    /** The last frame's time, in nanoseconds; 0 while none is timed. */
    public long lastNanos() {
        return frames == 0 ? 0 : nanos[(next + nanos.length - 1) % nanos.length];
    }

    /** The longest time a frame took, in milliseconds; 0 while none is timed. */
    public double mostMillis() {
        long most = 0;
        for (int at = 0; at < frames; at++) {
            most = Math.max(most, nanos[at]);
        }
        return most / NANOS_PER_MILLI;
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "%.3f ms a frame (%.3f at most)", averageMillis(), mostMillis());
    }
}

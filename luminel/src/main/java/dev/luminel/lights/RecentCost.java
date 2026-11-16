package dev.luminel.lights;

import java.util.Locale;

/**
 * What some work done each frame cost the processor of late, for the status: the average and the longest of the last
 * {@value #FRAMES} frames, in milliseconds, worked out again once that many more have been timed.
 */
public final class RecentCost {
    /** How many frames each average is taken over. */
    private static final int FRAMES = 240;
    private static final double NANOS_PER_MILLI = 1_000_000.0;

    private long sum;
    private long most;
    private int frames;
    private double averageMillis;
    private double mostMillis;

    /** Counts one frame's work, which took that many nanoseconds. */
    public void add(long nanos) {
        sum += nanos;
        most = Math.max(most, nanos);
        if (++frames == FRAMES) {
            averageMillis = sum / NANOS_PER_MILLI / FRAMES;
            mostMillis = most / NANOS_PER_MILLI;
            sum = 0;
            most = 0;
            frames = 0;
        }
    }

    public double averageMillis() {
        return averageMillis;
    }

    public double mostMillis() {
        return mostMillis;
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "%.3f ms a frame (%.3f at most)", averageMillis, mostMillis);
    }
}

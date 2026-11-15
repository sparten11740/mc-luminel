package dev.luminel.render;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;

/**
 * The light pass's times on the GPU over the last frames, which each version's pass timer adds to as its timer
 * queries come back, and the line the status command shows of them: frame rate alone hides what one pass costs.
 */
public final class PassTimes {
    /** How many finished frames the average runs over. */
    private static final int FRAMES = 120;
    /** Nanoseconds in a millisecond, as the queries count. */
    private static final double NANOS_PER_MILLI = 1_000_000.0;
    /** The report once the timer has given up, so the status says why no time is shown. */
    private static final String UNTIMED = "pass untimed: no GPU timer is to be had on this device";

    /** The last finished frames' pass times in nanoseconds, oldest first. */
    private final Deque<Long> finished = new ArrayDeque<>();
    /** Whether the timer has given up for good, which the report says while it has no times. */
    private boolean untimed;

    /** Adds a finished frame's pass time, in nanoseconds, forgetting the oldest beyond the window. */
    public void add(long nanos) {
        finished.addLast(nanos);
        if (finished.size() > FRAMES) {
            finished.pollFirst();
        }
    }

    /** Forgets every time, while the pass is not drawn, so the report never shows a pass that stopped. */
    public void clear() {
        finished.clear();
    }

    /** Notes that the timer has given up for good, as no GPU timer is to be had. */
    public void untimed() {
        untimed = true;
    }

    /**
     * The pass's average and worst time over the last frames, in milliseconds; that it goes untimed, once the timer
     * has given up; or null when nothing is timed yet.
     */
    public String report() {
        if (finished.isEmpty()) {
            return untimed ? UNTIMED : null;
        }
        long total = 0;
        long worst = 0;
        for (long nanos : finished) {
            total += nanos;
            worst = Math.max(worst, nanos);
        }
        return String.format(Locale.ROOT, "pass %.3f ms avg, %.3f ms worst, over %d frames",
            total / NANOS_PER_MILLI / finished.size(), worst / NANOS_PER_MILLI, finished.size());
    }
}

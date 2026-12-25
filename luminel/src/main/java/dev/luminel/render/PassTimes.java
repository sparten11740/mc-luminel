package dev.luminel.render;

import dev.luminel.lights.RecentCost;
import java.util.Locale;

/**
 * The light pass's times on the GPU over the last frames, which each version's pass timer adds to as its timer
 * queries come back, and the line the status command shows of them: frame rate alone hides what one pass costs.
 */
public final class PassTimes {
    /** How many finished frames the average runs over. */
    private static final int FRAMES = 120;
    /** The first pass, over the opaque world, as the report names it. */
    public static final String PASS = "pass";
    /** The second pass, over translucent geometry, as the report names it. */
    public static final String TRANSLUCENTS = "translucents";
    /** The three passes drawing the lights' beams in the air together, as the report names them. */
    public static final String HAZE = "haze";
    /** The report once the timer has given up, so the status says why no time is shown. */
    private static final String UNTIMED = " untimed: no GPU timer is to be had on this device";

    /** The pass timed, as the report names it. */
    private final String name;

    /** The last finished frames' pass times. */
    private final RecentCost finished = new RecentCost(FRAMES);
    /** Whether the timer has given up for good, which the report says while it has no times. */
    private boolean untimed;

    /** The times of the pass the report is to name so. */
    public PassTimes(String name) {
        this.name = name;
    }

    /** Adds a finished frame's pass time, in nanoseconds, forgetting the oldest beyond the window. */
    public void add(long nanos) {
        finished.add(nanos);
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
        if (finished.frames() == 0) {
            return untimed ? name + UNTIMED : null;
        }
        return String.format(Locale.ROOT, "%s %.3f ms avg, %.3f ms worst, over %d frames", name,
            finished.averageMillis(),
            finished.mostMillis(), finished.frames());
    }

    /**
     * The debug screen's few words on the pass and on Luminel's processor time each frame: the pass's average and worst
     * on the GPU, or that it goes untimed; then handing a lit frame to the GPU (the uploads, the copies and the passes'
     * calls, {@code draw}), where a driver making the CPU wait shows; then Luminel's own work, given in milliseconds.
     */
    public String summary(RecentCost draw, double workMillis) {
        String cpu = String.format(Locale.ROOT, "draw %.2f ms CPU (worst %.2f), %.2f ms CPU work", draw.averageMillis(),
            draw.mostMillis(), workMillis);
        if (finished.frames() == 0) {
            return untimed ? name + " untimed, " + cpu : cpu;
        }
        return String.format(Locale.ROOT, "%s %.2f ms GPU (worst %.2f), %s", name, finished.averageMillis(),
            finished.mostMillis(), cpu);
    }
}

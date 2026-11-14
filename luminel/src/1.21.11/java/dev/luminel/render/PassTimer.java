package dev.luminel.render;

//? if <26.1 {
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuQuery;
import dev.luminel.Luminel;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.OptionalLong;

/**
 * Times the light pass on the GPU with timer queries, since frame rate alone hides what one pass costs: each frame's
 * query is collected once the GPU has finished it, and the status command reads the last frames' average and worst.
 * Timer queries are one at a time per context, so if another mod has one open the timer gives up for good rather than
 * break it.
 */
public final class PassTimer {
    /** How many finished frames the average runs over. */
    private static final int FRAMES = 120;
    /** Nanoseconds in a millisecond, as the queries count. */
    private static final double NANOS_PER_MILLI = 1_000_000.0;

    /** The queries whose results the GPU has not given back yet, oldest first. */
    private final Deque<GpuQuery> pending = new ArrayDeque<>();
    /** The last finished frames' pass times in nanoseconds, oldest first. */
    private final Deque<Long> finished = new ArrayDeque<>();
    private GpuQuery open;
    private boolean gaveUp;

    /** Starts timing the pass about to be encoded. */
    public void begin(CommandEncoder encoder) {
        if (gaveUp) {
            return;
        }
        try {
            open = encoder.timerQueryBegin();
        } catch (IllegalStateException e) {
            gaveUp = true;
            Luminel.LOGGER.warn("Another timer query was open; the light pass goes untimed", e);
        }
    }

    /** Ends the pass's timing and collects what earlier frames have finished. */
    public void end(CommandEncoder encoder) {
        if (open == null) {
            return;
        }
        encoder.timerQueryEnd(open);
        pending.addLast(open);
        open = null;
        collect();
    }

    /** Forgets the times taken so far, while the pass is not drawn, so the report never shows a pass that stopped. */
    public void forget() {
        while (!pending.isEmpty()) {
            pending.pollFirst().close();
        }
        finished.clear();
    }

    private void collect() {
        while (!pending.isEmpty()) {
            OptionalLong nanos = pending.peekFirst().getValue();
            if (nanos.isEmpty()) {
                return;
            }
            pending.pollFirst().close();
            finished.addLast(nanos.getAsLong());
            if (finished.size() > FRAMES) {
                finished.pollFirst();
            }
        }
    }

    /** The pass's average and worst time over the last frames, in milliseconds, or null when nothing is timed yet. */
    public String report() {
        if (finished.isEmpty()) {
            return null;
        }
        long total = 0;
        long worst = 0;
        for (long nanos : finished) {
            total += nanos;
            worst = Math.max(worst, nanos);
        }
        return String.format("pass %.3f ms avg, %.3f ms worst, over %d frames", total / NANOS_PER_MILLI
            / finished.size(), worst / NANOS_PER_MILLI, finished.size());
    }
}
//?}

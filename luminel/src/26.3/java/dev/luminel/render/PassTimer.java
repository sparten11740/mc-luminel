package dev.luminel.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.GpuQueryPool;
import dev.luminel.Luminel;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.OptionalLong;

/**
 * Times the light pass on the GPU, since frame rate alone hides what one pass costs: a timestamp is written either side
 * of the pass, into a pool with room for the frames still on the GPU, each frame's timing is collected once the GPU
 * has written both, and the status command reads the last frames' average and worst. A device without timestamps
 * leaves the pass untimed, and the status says so. It times as src/1.21.11's does from 26.2, on 26.3's classes.
 */
public final class PassTimer {
    /** How many finished frames the average runs over. */
    private static final int FRAMES = 120;
    /** How many frames' timings can be on the GPU at once; a frame finding them all taken goes untimed. */
    private static final int IN_FLIGHT = 8;
    /** Nanoseconds in a millisecond, as the timings count. */
    private static final double NANOS_PER_MILLI = 1_000_000.0;
    /** The report once the timer has given up, so the status says why no time is shown. */
    private static final String UNTIMED = "pass untimed: no GPU timer is to be had on this device";

    /** The last finished frames' pass times in nanoseconds, oldest first. */
    private final Deque<Long> finished = new ArrayDeque<>();
    /** The frames whose timestamps the GPU has not given back yet, oldest first, each the index of its pair. */
    private final Deque<Integer> pending = new ArrayDeque<>();
    /** The timestamps, two a frame (before the pass and after it), made as the first pass is timed. */
    private GpuQueryPool timestamps;
    /** The pair the next frame writes into. */
    private int nextPair;
    /** The pair of the pass being timed now, or -1 when it goes untimed. */
    private int open = -1;
    private boolean gaveUp;

    /** Starts timing the pass about to be encoded. */
    public void begin(CommandEncoder encoder) {
        if (gaveUp || timestamps == null && !makeTimestamps()) {
            return;
        }
        if (pending.size() < IN_FLIGHT) {
            open = nextPair;
            nextPair = (nextPair + 1) % IN_FLIGHT;
            encoder.writeTimestamp(timestamps, open * 2);
        }
    }

    /** Ends the pass's timing and collects what earlier frames have finished. */
    public void end(CommandEncoder encoder) {
        if (open < 0) {
            return;
        }
        encoder.writeTimestamp(timestamps, open * 2 + 1);
        pending.addLast(open);
        open = -1;
        collect();
    }

    /** Forgets the times taken so far, while the pass is not drawn, so the report never shows a pass that stopped. */
    public void forget() {
        pending.clear();
        finished.clear();
    }

    private void collect() {
        while (!pending.isEmpty()) {
            OptionalLong nanos = timeOf(pending.peekFirst());
            if (nanos.isEmpty()) {
                return;
            }
            pending.pollFirst();
            finished.addLast(nanos.getAsLong());
            if (finished.size() > FRAMES) {
                finished.pollFirst();
            }
        }
    }

    /**
     * The pass time between a pair of timestamps, in nanoseconds, or nothing while the GPU has not written both. A
     * device whose timestamps read zero, as macOS's OpenGL does, has none to give, and the timer gives up for good.
     */
    private OptionalLong timeOf(int pair) {
        OptionalLong[] ends = timestamps.getValues(pair * 2, 2);
        if (ends[0].isEmpty() || ends[1].isEmpty()) {
            return OptionalLong.empty();
        }
        if (ends[1].getAsLong() == 0) {
            gaveUp = true;
            pending.clear();
            Luminel.LOGGER.warn("The device's timestamps read zero; the light pass goes untimed");
            return OptionalLong.empty();
        }
        double period = RenderSystem.getDevice().getDeviceInfo().timestampPeriod();
        return OptionalLong.of((long) ((ends[1].getAsLong() - ends[0].getAsLong()) * period));
    }

    /** Makes the timestamp pool, giving up for good if the device has none to give. */
    private boolean makeTimestamps() {
        try {
            timestamps = RenderSystem.getDevice().createTimestampQueryPool(IN_FLIGHT * 2);
            return true;
        } catch (RuntimeException e) {
            gaveUp = true;
            Luminel.LOGGER.warn("The device gives no timestamps; the light pass goes untimed", e);
            return false;
        }
    }

    /**
     * The pass's average and worst time over the last frames, in milliseconds; that it goes untimed, once the timer
     * has given up; or null when nothing is timed yet.
     */
    public String report() {
        if (finished.isEmpty()) {
            return gaveUp ? UNTIMED : null;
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

package dev.luminel.render;

import com.mojang.blaze3d.systems.CommandEncoder;
import dev.luminel.Luminel;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.OptionalLong;
//? if <26.2 {
import com.mojang.blaze3d.systems.GpuQuery;
//?} else {
/*import com.mojang.blaze3d.systems.GpuQueryPool;
import com.mojang.blaze3d.systems.RenderSystem;
*///?}

/**
 * Times the light pass on the GPU, since frame rate alone hides what one pass costs: each frame's timing is collected
 * once the GPU has finished it, and its time goes to the shared {@link PassTimes} the status command reads. Before
 * 26.2 a timer query wraps the pass; timer queries are one at a time per context, so if another mod has one open the
 * timer gives up for good rather than break it. From 26.2 a timestamp is written either side of the pass instead, into
 * a pool with room for the frames still on the GPU; a device without timestamps leaves the pass untimed.
 */
public final class PassTimer {
    private final PassTimes times = new PassTimes();
    private boolean gaveUp;
    //? if <26.2 {
    /** The queries whose results the GPU has not given back yet, oldest first. */
    private final Deque<GpuQuery> pending = new ArrayDeque<>();
    private GpuQuery open;
    //?} else {
    /*/^* How many frames' timings can be on the GPU at once; a frame finding them all taken goes untimed. ^/
    private static final int IN_FLIGHT = 8;

    /^* The timestamps, two a frame (before the pass and after it), made as the first pass is timed. ^/
    private GpuQueryPool timestamps;
    /^* The frames whose timestamps the GPU has not given back yet, oldest first, each the index of its pair. ^/
    private final Deque<Integer> pending = new ArrayDeque<>();
    /^* The pair the next frame writes into. ^/
    private int nextPair;
    /^* The pair of the pass being timed now, or -1 when it goes untimed. ^/
    private int open = -1;
    *///?}

    /** Starts timing the pass about to be encoded. */
    public void begin(CommandEncoder encoder) {
        if (gaveUp) {
            return;
        }
        //? if <26.2 {
        try {
            open = encoder.timerQueryBegin();
        } catch (IllegalStateException e) {
            giveUp();
            Luminel.LOGGER.warn("Another timer query was open; the light pass goes untimed", e);
        }
        //?} else {
        /*if (timestamps == null && !makeTimestamps()) {
            return;
        }
        if (pending.size() < IN_FLIGHT) {
            open = nextPair;
            nextPair = (nextPair + 1) % IN_FLIGHT;
            encoder.writeTimestamp(timestamps, open * 2);
        }
        *///?}
    }

    /** Ends the pass's timing and collects what earlier frames have finished. */
    public void end(CommandEncoder encoder) {
        //? if <26.2 {
        if (open == null) {
            return;
        }
        encoder.timerQueryEnd(open);
        pending.addLast(open);
        open = null;
        //?} else {
        /*if (open < 0) {
            return;
        }
        encoder.writeTimestamp(timestamps, open * 2 + 1);
        pending.addLast(open);
        open = -1;
        *///?}
        collect();
    }

    /** Forgets the times taken so far, while the pass is not drawn, so the report never shows a pass that stopped. */
    public void forget() {
        //? if <26.2 {
        while (!pending.isEmpty()) {
            pending.pollFirst().close();
        }
        //?} else
        /*pending.clear();*/
        times.clear();
    }

    private void collect() {
        while (!pending.isEmpty()) {
            OptionalLong nanos = timeOf(pending.peekFirst());
            if (nanos.isEmpty()) {
                return;
            }
            //? if <26.2 {
            pending.pollFirst().close();
            //?} else
            /*pending.pollFirst();*/
            times.add(nanos.getAsLong());
        }
    }
    //? if <26.2 {

    /** The pass time a query measured, in nanoseconds, or nothing while the GPU has not finished it. */
    private static OptionalLong timeOf(GpuQuery query) {
        return query.getValue();
    }
    //?} else {
    /*

    /^*
     * The pass time between a pair of timestamps, in nanoseconds, or nothing while the GPU has not written both. A
     * device whose timestamps read zero, as macOS's OpenGL does, has none to give, and the timer gives up for good.
     ^/
    private OptionalLong timeOf(int pair) {
        OptionalLong[] ends = timestamps.getValues(pair * 2, 2);
        if (ends[0].isEmpty() || ends[1].isEmpty()) {
            return OptionalLong.empty();
        }
        if (ends[1].getAsLong() == 0) {
            giveUp();
            pending.clear();
            Luminel.LOGGER.warn("The device's timestamps read zero; the light pass goes untimed");
            return OptionalLong.empty();
        }
        double period = RenderSystem.getDevice().getDeviceInfo().timestampPeriod();
        return OptionalLong.of((long) ((ends[1].getAsLong() - ends[0].getAsLong()) * period));
    }

    /^* Makes the timestamp pool, giving up for good if the device has none to give. ^/
    private boolean makeTimestamps() {
        try {
            timestamps = RenderSystem.getDevice().createTimestampQueryPool(IN_FLIGHT * 2);
            return true;
        } catch (RuntimeException e) {
            giveUp();
            Luminel.LOGGER.warn("The device gives no timestamps; the light pass goes untimed", e);
            return false;
        }
    }
    *///?}

    /** Gives up timing the pass for good, which the report then says. */
    private void giveUp() {
        gaveUp = true;
        times.untimed();
    }

    /**
     * The pass's average and worst time over the last frames; that it goes untimed, once the timer has given up; or
     * null when nothing is timed yet.
     */
    public String report() {
        return times.report();
    }
}

package dev.luminel.render;

//? if >=26.2 {
/*import com.mojang.blaze3d.systems.GpuQueryPool;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.luminel.Luminel;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.OptionalLong;

/^*
 * Times the light pass on the GPU from 26.2, with a timestamp written either side of it, into a pool with room for
 * the frames still on the GPU: each frame's timing is collected once the GPU has written both, and its time goes to
 * the shared {@link PassTimes} the status command reads. A device without timestamps leaves the pass untimed, and the
 * status says so.
 ^/
public final class TimestampPassTimer implements PassClock {
    /^* How many frames' timings can be on the GPU at once; a frame finding them all taken goes untimed. ^/
    private static final int IN_FLIGHT = 8;

    private final PassTimes times;
    /^* The frames whose timestamps the GPU has not given back yet, oldest first, each the index of its pair. ^/
    private final Deque<Integer> pending = new ArrayDeque<>();
    /^* The timestamps, two a frame (before the pass and after it), made as the first pass is timed. ^/
    private GpuQueryPool timestamps;
    /^* The pair the next frame writes into. ^/
    private int nextPair;
    /^* The pair of the pass being timed now, or -1 when it goes untimed. ^/
    private int open = -1;
    private boolean gaveUp;

    /^* Times the pass the report is to name so ({@link PassTimes#PASS}). ^/
    public TimestampPassTimer(String name) {
        times = new PassTimes(name);
    }

    @Override
    public void begin() {
        if (gaveUp || timestamps == null && !makeTimestamps()) {
            return;
        }
        if (pending.size() < IN_FLIGHT) {
            open = nextPair;
            nextPair = (nextPair + 1) % IN_FLIGHT;
            RenderSystem.getDevice().createCommandEncoder().writeTimestamp(timestamps, open * 2);
        }
    }

    @Override
    public void end() {
        if (open >= 0) {
            RenderSystem.getDevice().createCommandEncoder().writeTimestamp(timestamps, open * 2 + 1);
            pending.addLast(open);
            open = -1;
        }
        collect();
    }

    @Override
    public void forget() {
        pending.clear();
        times.clear();
    }

    private void collect() {
        while (!pending.isEmpty()) {
            OptionalLong nanos = timeOf(pending.peekFirst());
            if (nanos.isEmpty()) {
                return;
            }
            pending.pollFirst();
            times.add(nanos.getAsLong());
        }
    }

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

    /^* Gives up timing the pass for good, which the report then says. ^/
    private void giveUp() {
        gaveUp = true;
        times.untimed();
    }

    @Override
    public String report() {
        return times.report();
    }

    @Override
    public PassTimes times() {
        return times;
    }
}
*///?}

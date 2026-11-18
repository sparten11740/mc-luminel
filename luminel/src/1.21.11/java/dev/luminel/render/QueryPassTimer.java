package dev.luminel.render;

//? if <26.2 {
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuQuery;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;
import dev.luminel.Luminel;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.OptionalLong;
import org.lwjgl.opengl.GL11C;

/**
 * Times the light pass on the GPU before 26.2 with a timer query round it, into the {@link PassTimes} the status
 * reads, as 1.21.1's {@code PassTimer} does: a frame every quarter of a second, when and as {@link PassTiming} says,
 * on macOS's OpenGL, which misreads a query begun on a busy or an idle GPU, the GPU first settled and woken with a
 * pixel to clear. If another mod has a timer query open, it gives up for good.
 */
public final class QueryPassTimer implements PassClock {
    /** How long after one timed frame the next may be timed, in nanoseconds. */
    private static final long TIMED_EVERY_NANOS = 250_000_000L;
    /** The wake-up texture's usage; from 26.1 the command encoder clears only a texture it may copy into. */
    private static final int WAKE_UP_USAGE = GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_DST;

    private final PassTimes times;
    private boolean gaveUp;
    /** The queries whose results the GPU has not given back yet, oldest first. */
    private final Deque<GpuQuery> pending = new ArrayDeque<>();
    private GpuQuery open;
    /** When the next frame may be timed, by {@link System#nanoTime()}. */
    private long nextTimed;
    /** The one-pixel texture the GPU clears to wake up before the timed pass; null until first timed. */
    private GpuTexture wakeUp;

    /** Times the pass the report is to name so ({@link PassTimes#PASS}). */
    public QueryPassTimer(String name) {
        times = new PassTimes(name);
    }

    @Override
    public void begin() {
        long now = System.nanoTime();
        if (!PassTiming.GAME.times(now)) {
            forget();
            return;
        }
        if (gaveUp || now - nextTimed < 0) {
            return;
        }
        nextTimed = now + TIMED_EVERY_NANOS;
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        if (PassTiming.GAME.settles(now)) {
            settle(encoder);
        }
        try {
            open = encoder.timerQueryBegin();
        } catch (IllegalStateException e) {
            giveUp();
            Luminel.LOGGER.warn("Another timer query was open; the light pass goes untimed", e);
        }
    }

    @Override
    public void end() {
        if (open != null) {
            RenderSystem.getDevice().createCommandEncoder().timerQueryEnd(open);
            pending.addLast(open);
            open = null;
        }
        collect();
    }

    @Override
    public void forget() {
        while (!pending.isEmpty()) {
            pending.pollFirst().close();
        }
        times.clear();
    }

    private void collect() {
        while (!pending.isEmpty()) {
            OptionalLong nanos = timeOf(pending.peekFirst());
            if (nanos.isEmpty()) {
                return;
            }
            pending.pollFirst().close();
            times.add(nanos.getAsLong());
        }
    }

    /** The pass time a query measured, in nanoseconds, or nothing while the GPU has not finished it. */
    private static OptionalLong timeOf(GpuQuery query) {
        return query.getValue();
    }

    /**
     * Waits for the GPU to finish the frame's earlier passes, then wakes it with a pixel to clear. The wait is OpenGL's
     * own, as the game waits on its fences without flushing first, which macOS's OpenGL then never signals in time.
     */
    private void settle(CommandEncoder encoder) {
        GL11C.glFinish();
        if (wakeUp == null) {
            wakeUp = RenderSystem.getDevice().createTexture(() -> "Luminel timer wake-up", WAKE_UP_USAGE,
                TextureFormat.RGBA8, 1, 1, 1, 1);
        }
        encoder.clearColorTexture(wakeUp, 0);
    }

    /** Gives up timing the pass for good, which the report then says. */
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
//?}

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
 * Times the light pass on the GPU before 26.2, with a timer query round it: each timed frame's query is collected
 * once the GPU has finished it, and its time goes to the shared {@link PassTimes} the status command reads.
 * <p>
 * A query wraps the pass on a frame every quarter of a second, and that frame first waits until the GPU has done
 * everything sent before the pass, then has it clear a texture of one pixel. A timer query begun while the GPU is
 * still busy with the frame's earlier passes does not bracket the pass on macOS's OpenGL, run on tile based GPUs
 * through Metal: set beside the GPU's own trace, frame by frame, it read about a tenth of a millisecond short, below
 * zero for one light; begun on a GPU that has just gone idle, it reads the GPU waking up as well, which the cleared
 * pixel takes on instead. Waiting for the GPU costs the timed frame whatever the GPU still had to do, which is why
 * only a frame every quarter of a second is timed. Timer queries are one at a time per context, so if another mod has
 * one open the timer gives up for good rather than break it.
 */
public final class QueryPassTimer implements PassClock {
    /** How long after one timed frame the next may be timed, in nanoseconds: waiting for the GPU costs the frame. */
    private static final long TIMED_EVERY_NANOS = 250_000_000L;
    /**
     * The usage of the wake-up texture: drawn into, and cleared by the command encoder, which from 26.1 clears only a
     * texture it may copy into.
     */
    private static final int WAKE_UP_USAGE = GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_DST;

    private final PassTimes times = new PassTimes();
    private boolean gaveUp;
    /** The queries whose results the GPU has not given back yet, oldest first. */
    private final Deque<GpuQuery> pending = new ArrayDeque<>();
    private GpuQuery open;
    /** When the next frame may be timed, by {@link System#nanoTime()}. */
    private long nextTimed;
    /** The texture of one pixel the GPU clears to wake up before the timed pass, made as the first pass is timed. */
    private GpuTexture wakeUp;

    @Override
    public void begin() {
        long now = System.nanoTime();
        if (gaveUp || now - nextTimed < 0) {
            return;
        }
        nextTimed = now + TIMED_EVERY_NANOS;
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        settle(encoder);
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
     * Readies the GPU for the timed pass: waits until it has done everything sent before it, so none of the frame's
     * earlier passes still runs as the pass is timed, and then wakes it with a pixel to clear, so the pass is not
     * charged for its waking. The wait is OpenGL's own: a fence of the game's is waited on without flushing what was
     * sent before it, which macOS's OpenGL then never signals in time.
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
}
//?}

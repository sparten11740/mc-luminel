package dev.luminel.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import dev.luminel.Luminel;
import java.util.ArrayDeque;
import java.util.Deque;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;

/**
 * Times the light pass on the GPU with OpenGL's timer queries, each read once the GPU has finished it, never waited
 * for, into the {@link PassTimes} the status reads.
 *
 * <p>A frame every quarter of a second is timed, when and as {@link PassTiming} says: on macOS's OpenGL, where a query
 * begun on a busy GPU does not bracket the pass and one begun on an idle GPU counts its waking, the frame first waits
 * for the GPU and has it clear one pixel, and only while the times are read. Timer queries run one at a time per
 * context, so if another mod has one open the timer gives up for good.
 */
public final class PassTimer implements PassClock {
    /** How long after one timed frame the next may be timed, in nanoseconds. */
    private static final long TIMED_EVERY_NANOS = 250_000_000L;

    private final PassTimes times;
    /** The queries whose results the GPU has not given back yet, oldest first. */
    private final Deque<Integer> pending = new ArrayDeque<>();
    /** Queries read and free to use again, so a query object is not made and deleted every frame. */
    private final Deque<Integer> spare = new ArrayDeque<>();
    /** The query timing the pass being drawn, or 0 when none is. */
    private int open;
    private boolean gaveUp;
    /** When the next frame may be timed, by {@link System#nanoTime()}. */
    private long nextTimed;
    /** The one-pixel framebuffer the GPU clears to wake up before the timed pass; 0 until first timed. */
    private int wakeUp;

    /** Times the pass the report is to name so ({@link PassTimes#PASS}). */
    public PassTimer(String name) {
        times = new PassTimes(name);
    }

    @Override
    public void begin() {
        if (gaveUp) {
            return;
        }
        long now = System.nanoTime();
        if (!PassTiming.GAME.times(now)) {
            forget();
            return;
        }
        if (now - nextTimed < 0) {
            return;
        }
        nextTimed = now + TIMED_EVERY_NANOS;
        if (GL15.glGetQueryi(GL33.GL_TIME_ELAPSED, GL15.GL_CURRENT_QUERY) != 0) {
            gaveUp = true;
            times.untimed();
            Luminel.LOGGER.warn("Another timer query was open; the light pass goes untimed");
            return;
        }
        if (PassTiming.GAME.settles(now)) {
            settle();
        }
        open = spare.isEmpty() ? GL15.glGenQueries() : spare.pollFirst();
        GL15.glBeginQuery(GL33.GL_TIME_ELAPSED, open);
    }

    @Override
    public void end() {
        if (open != 0) {
            GL15.glEndQuery(GL33.GL_TIME_ELAPSED);
            pending.addLast(open);
            open = 0;
        }
        collect();
    }

    @Override
    public void forget() {
        while (!pending.isEmpty()) {
            spare.addLast(pending.pollFirst());
        }
        times.clear();
    }

    @Override
    public String report() {
        return times.report();
    }

    @Override
    public PassTimes times() {
        return times;
    }

    private void collect() {
        while (!pending.isEmpty()) {
            int query = pending.peekFirst();
            if (GL15.glGetQueryObjecti(query, GL15.GL_QUERY_RESULT_AVAILABLE) == 0) {
                return;
            }
            times.add(GL33.glGetQueryObjecti64(query, GL15.GL_QUERY_RESULT));
            spare.addLast(pending.pollFirst());
        }
    }

    /**
     * Waits for the GPU to finish the frame's earlier passes, then wakes it with a pixel to clear, so the timed pass is
     * charged for neither; the clear colour is left as the game set it and the bound framebuffer restored.
     */
    private void settle() {
        GL11.glFinish();
        if (wakeUp == 0) {
            wakeUp = wakeUpTarget();
        }
        int bound = GlStateManager.getBoundFramebuffer();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, wakeUp);
        GlStateManager._clear(GL11.GL_COLOR_BUFFER_BIT, false);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
    }

    /** A framebuffer holding a texture of one pixel, for the GPU to clear as it wakes up. */
    private static int wakeUpTarget() {
        int pixel = TextureUtil.generateTextureId();
        GlStateManager._bindTexture(pixel);
        GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, 1, 1, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE,
            null);
        GlStateManager._bindTexture(0);
        int framebuffer = GlStateManager.glGenFramebuffers();
        int bound = GlStateManager.getBoundFramebuffer();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
            pixel, 0);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
        return framebuffer;
    }
}

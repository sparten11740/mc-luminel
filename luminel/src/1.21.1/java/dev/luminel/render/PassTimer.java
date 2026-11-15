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
 * Times the light pass on the GPU with OpenGL's timer queries ({@code GL_TIME_ELAPSED}, core since 3.3, so macOS's 4.1
 * has them), since frame rate alone hides what one pass costs: each timed frame's query is read once the GPU has
 * finished it, never waited for, and its time goes to the shared {@link PassTimes} the status command reads.
 * <p>
 * A query wraps the pass on a frame every quarter of a second, and that frame first waits until the GPU has done
 * everything sent before the pass, then has it clear a texture of one pixel, as 1.21.11's timer does. A timer query
 * begun while the GPU is still busy with the frame's earlier passes does not bracket the pass on macOS's OpenGL, run on
 * tile based GPUs through Metal: it reads about a tenth of a millisecond short, below zero for a pass shorter than that
 * (one light's quad); begun on a GPU that has just gone idle, it reads the GPU waking up as well, which the cleared
 * pixel takes on instead. Waiting for the GPU costs the timed frame whatever the GPU still had to do, which is why only
 * a frame every quarter of a second is timed. Timer queries run one at a time per context, so if another mod has one
 * open the timer gives up for good rather than break it.
 */
public final class PassTimer {
    /** How long after one timed frame the next may be timed, in nanoseconds: waiting for the GPU costs the frame. */
    private static final long TIMED_EVERY_NANOS = 250_000_000L;

    private final PassTimes times = new PassTimes();
    /** The queries whose results the GPU has not given back yet, oldest first. */
    private final Deque<Integer> pending = new ArrayDeque<>();
    /** Queries read and free to use again, so a query object is not made and deleted every frame. */
    private final Deque<Integer> spare = new ArrayDeque<>();
    /** The query timing the pass being drawn, or 0 when none is. */
    private int open;
    private boolean gaveUp;
    /** When the next frame may be timed, by {@link System#nanoTime()}. */
    private long nextTimed;
    /** The framebuffer holding a texture of one pixel the GPU clears to wake up before the timed pass; 0 until the
     * first pass is timed. */
    private int wakeUp;

    /** Starts timing the pass about to be drawn, when this frame is one to time. */
    public void begin() {
        if (gaveUp) {
            return;
        }
        long now = System.nanoTime();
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
        settle();
        open = spare.isEmpty() ? GL15.glGenQueries() : spare.pollFirst();
        GL15.glBeginQuery(GL33.GL_TIME_ELAPSED, open);
    }

    /** Ends the pass's timing, if it was timed, and reads what earlier frames' queries have finished. */
    public void end() {
        if (open != 0) {
            GL15.glEndQuery(GL33.GL_TIME_ELAPSED);
            pending.addLast(open);
            open = 0;
        }
        collect();
    }

    /** Forgets the times taken so far, while the pass is not drawn, so the report never shows a pass that stopped. */
    public void forget() {
        while (!pending.isEmpty()) {
            spare.addLast(pending.pollFirst());
        }
        times.clear();
    }

    /**
     * The pass's average and worst time over the last frames timed; that it goes untimed, once the timer has given
     * up; or null when nothing is timed yet.
     */
    public String report() {
        return times.report();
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
     * Readies the GPU for the timed pass: waits until it has done everything sent before it, so none of the frame's
     * earlier passes still runs as the pass is timed, and then wakes it with a pixel to clear, so the pass is not
     * charged for its waking. The clear takes whatever clear colour the game last set, and the framebuffer bound before
     * is bound again.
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

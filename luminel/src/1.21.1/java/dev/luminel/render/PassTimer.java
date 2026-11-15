package dev.luminel.render;

import dev.luminel.Luminel;
import java.util.ArrayDeque;
import java.util.Deque;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL33;

/**
 * Times the light pass on the GPU with OpenGL's timer queries ({@code GL_TIME_ELAPSED}, core since 3.3, so macOS's 4.1
 * has them): each frame's query is read once the GPU has finished it, never waited for, and its time goes to the
 * shared {@link PassTimes} the status command reads. Timer queries run one at a time per context, so if another mod
 * has one open the timer gives up for good rather than break it.
 */
public final class PassTimer {
    private final PassTimes times = new PassTimes();
    /** The queries whose results the GPU has not given back yet, oldest first. */
    private final Deque<Integer> pending = new ArrayDeque<>();
    /** Queries read and free to use again, so a query object is not made and deleted every frame. */
    private final Deque<Integer> spare = new ArrayDeque<>();
    /** The query timing the pass being drawn, or 0 when none is. */
    private int open;
    private boolean gaveUp;

    /** Starts timing the pass about to be drawn. */
    public void begin() {
        if (gaveUp) {
            return;
        }
        if (GL15.glGetQueryi(GL33.GL_TIME_ELAPSED, GL15.GL_CURRENT_QUERY) != 0) {
            gaveUp = true;
            Luminel.LOGGER.warn("Another timer query was open; the light pass goes untimed");
            return;
        }
        open = spare.isEmpty() ? GL15.glGenQueries() : spare.pollFirst();
        GL15.glBeginQuery(GL33.GL_TIME_ELAPSED, open);
    }

    /** Ends the pass's timing and reads what earlier frames' queries have finished. */
    public void end() {
        if (open == 0) {
            return;
        }
        GL15.glEndQuery(GL33.GL_TIME_ELAPSED);
        pending.addLast(open);
        open = 0;
        collect();
    }

    /** Forgets the times taken so far, while the pass is not drawn, so the report never shows a pass that stopped. */
    public void forget() {
        while (!pending.isEmpty()) {
            spare.addLast(pending.pollFirst());
        }
        times.clear();
    }

    /** The pass's average and worst time over the last frames, or null when nothing is timed yet. */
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
}

package dev.luminel.render;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Consumer;

/**
 * The timer queries a pass timer has ended and not read yet, oldest first, each asked whether it is done only once it
 * is a few frames old: asking the driver makes the CPU wait for its thread on NVIDIA's threaded driver, and a query is
 * never done sooner than the GPU is through its frame.
 *
 * @param <Q> a query
 */
public final class PendingQueries<Q> {
    /** How many frames after it ended a query is first asked whether it is done. */
    public static final int FRAMES_BEFORE_ASKED = 3;

    private final Deque<Q> queries = new ArrayDeque<>();
    private final Deque<Long> endedAt = new ArrayDeque<>();
    private long frame;

    /** Counts a frame of the pass drawn. */
    public void frame() {
        frame++;
    }

    /** Keeps a query ended this frame. */
    public void add(Q query) {
        queries.addLast(query);
        endedAt.addLast(frame);
    }

    /** The oldest query, if it is old enough to be asked whether it is done, else null. */
    public Q oldestToAsk() {
        if (queries.isEmpty() || frame - endedAt.peekFirst() < FRAMES_BEFORE_ASKED) {
            return null;
        }
        return queries.peekFirst();
    }

    /** Forgets the oldest query, read or given up on, and answers it. */
    public Q removeOldest() {
        endedAt.pollFirst();
        return queries.pollFirst();
    }

    /** Hands every query to {@code release} and forgets them all. */
    public void clear(Consumer<Q> release) {
        while (!queries.isEmpty()) {
            release.accept(removeOldest());
        }
    }
}

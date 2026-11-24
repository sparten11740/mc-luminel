package dev.luminel.render;

import dev.luminel.Luminel;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.OptionalLong;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.opengl.GLCapabilities;

/**
 * Times the light pass on an OpenGL device with a timestamp written either side of it, each pair read once the GPU has
 * written both, never waited for, into the {@link PassTimes} the status reads. Timestamps run beside the timer query
 * the game opens round each frame while the debug screen shows the GPU's use, where a second timer query cannot.
 *
 * <p>A frame every quarter of a second is timed, when and as {@link PassTiming} says. Where the driver keeps no
 * timestamps, as macOS's, a timer query brackets the pass instead, in a frame no other has one open; there the GPU is
 * first settled and woken, while the times are read.
 */
public final class GlPassTimer implements PassClock {
    /** How long after one timed frame the next may be timed, in nanoseconds. */
    private static final long TIMED_EVERY_NANOS = 250_000_000L;
    /**
     * How many frames due in a row may find another timer query open before the times shown are dropped as stale: a
     * second's worth, as the game keeps one open on every frame while the debug screen shows the GPU's use.
     */
    private static final int SKIPS_BEFORE_STALE = 4;

    /** The pass timed, as the report and the log name it. */
    private final String name;
    private final PassTimes times;
    /** Has the GPU clear a pixel, so a pass timed on a settled GPU is not charged for its waking. */
    private final Runnable wakeUp;
    /** The frames' queries whose results the GPU has not given back yet, oldest first. */
    private final PendingQueries<Bracket> pending = new PendingQueries<>();
    /** Queries read and free to use again, so none is made and deleted every frame. */
    private final Deque<Bracket> spare = new ArrayDeque<>();
    /** The queries timing the pass being drawn, or null when none is. */
    private Bracket open;
    /** How the pass is timed; null until the first frame timed finds out. */
    private Clock clock;
    /** When the next frame may be timed, by {@link System#nanoTime()}. */
    private long nextTimed;
    /** How many frames due in a row found another timer query open. */
    private int skipped;

    /** Times the pass the report is to name so ({@link PassTimes#PASS}), the GPU woken by {@code wakeUp}. */
    public GlPassTimer(String name, Runnable wakeUp) {
        this.name = name;
        times = new PassTimes(name);
        this.wakeUp = wakeUp;
    }

    /** The ways the driver lets the pass be timed. */
    private enum Clock { TIMESTAMPS, TIMER_QUERY, NONE }

    /** The queries of one frame's pass: a timestamp before it and one after, or a timer query in {@code before}. */
    private record Bracket(int before, int after) {
    }

    @Override
    public void begin() {
        long now = System.nanoTime();
        if (!PassTiming.GAME.times(now)) {
            forget();
            return;
        }
        if (clock == null) {
            clock = findClock();
        }
        if (clock == Clock.NONE || now - nextTimed < 0) {
            return;
        }
        nextTimed = now + TIMED_EVERY_NANOS;
        if (clock == Clock.TIMER_QUERY && timerQueryOpen()) {
            if (++skipped == SKIPS_BEFORE_STALE) {
                times.clear();
            }
            return;
        }
        skipped = 0;
        if (PassTiming.GAME.settles(now)) {
            GL11C.glFinish();
            wakeUp.run();
        }
        open = spare.isEmpty() ? newBracket() : spare.pollFirst();
        if (clock == Clock.TIMESTAMPS) {
            GL33C.glQueryCounter(open.before(), GL33C.GL_TIMESTAMP);
        } else {
            GL15C.glBeginQuery(GL33C.GL_TIME_ELAPSED, open.before());
        }
    }

    @Override
    public void end() {
        if (open != null) {
            if (clock == Clock.TIMESTAMPS) {
                GL33C.glQueryCounter(open.after(), GL33C.GL_TIMESTAMP);
            } else {
                GL15C.glEndQuery(GL33C.GL_TIME_ELAPSED);
            }
            pending.add(open);
            open = null;
        }
        pending.frame();
        collect();
    }

    @Override
    public void forget() {
        pending.clear(spare::addLast);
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
        for (Bracket bracket = pending.oldestToAsk(); bracket != null; bracket = pending.oldestToAsk()) {
            OptionalLong nanos = clock == Clock.TIMESTAMPS ? betweenTimestamps(bracket) : timerQueryResult(bracket);
            if (nanos.isEmpty()) {
                return;
            }
            if (nanos.getAsLong() >= 0) {
                times.add(nanos.getAsLong());
            }
            spare.addLast(pending.removeOldest());
        }
    }

    /** A new bracket of queries: two timestamps, or one timer query. */
    private Bracket newBracket() {
        return new Bracket(GL15C.glGenQueries(), clock == Clock.TIMESTAMPS ? GL15C.glGenQueries() : 0);
    }

    /**
     * The nanoseconds between a bracket's timestamps, or nothing while the GPU has not written both; below zero where
     * a counter narrower than 64 bits wrapped between them, which the caller drops.
     */
    private static OptionalLong betweenTimestamps(Bracket bracket) {
        if (!written(bracket.after()) || !written(bracket.before())) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(GL33C.glGetQueryObjecti64(bracket.after(), GL15C.GL_QUERY_RESULT)
            - GL33C.glGetQueryObjecti64(bracket.before(), GL15C.GL_QUERY_RESULT));
    }

    /** The nanoseconds a bracket's timer query measured, or nothing while the GPU has not finished it. */
    private static OptionalLong timerQueryResult(Bracket bracket) {
        if (!written(bracket.before())) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(GL33C.glGetQueryObjecti64(bracket.before(), GL15C.GL_QUERY_RESULT));
    }

    /** Whether the GPU has written a query's result. */
    private static boolean written(int query) {
        return GL15C.glGetQueryObjecti(query, GL15C.GL_QUERY_RESULT_AVAILABLE) != 0;
    }

    /** Whether a timer query, the game's or another mod's, is open, as only one may be at a time. */
    private static boolean timerQueryOpen() {
        return GL15C.glGetQueryi(GL33C.GL_TIME_ELAPSED, GL15C.GL_CURRENT_QUERY) != 0;
    }

    /** How the driver lets the pass be timed, which the log says once. */
    private Clock findClock() {
        GLCapabilities driver = GL.getCapabilities();
        if (!driver.OpenGL33 && !driver.GL_ARB_timer_query) {
            times.untimed();
            Luminel.LOGGER.warn("The driver has no GPU timer; the light pass ({}) goes untimed", name);
            return Clock.NONE;
        }
        if (GL15C.glGetQueryi(GL33C.GL_TIMESTAMP, GL15C.GL_QUERY_COUNTER_BITS) == 0) {
            Luminel.LOGGER.info("The light pass ({}) is timed by a timer query: the driver keeps no timestamps",
                name);
            return Clock.TIMER_QUERY;
        }
        Luminel.LOGGER.info("The light pass ({}) is timed by the GPU's timestamps", name);
        return Clock.TIMESTAMPS;
    }
}

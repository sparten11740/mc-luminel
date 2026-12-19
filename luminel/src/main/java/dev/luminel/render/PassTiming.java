package dev.luminel.render;

import java.util.Locale;

/**
 * When the light pass's timers time a frame and when the OpenGL one first makes the GPU finish everything sent before
 * it.
 * Waiting for the GPU drains the driver and stalls the frame, so players never pay for it: everywhere but macOS the
 * pass is timed as it runs. macOS's OpenGL keeps no timestamps and misreads a timer query begun on a busy or an idle
 * GPU, so there the pass is timed, on a settled GPU, only for a while after a status; the debug screen, which a player
 * may keep open, never starts it.
 */
public final class PassTiming {
    /** How long after one timed frame the next may be timed, in nanoseconds. */
    static final long TIMED_EVERY_NANOS = 250_000_000L;
    /** How long after its times were last read the pass is still timed on macOS, in nanoseconds. */
    static final long READ_KEEPS_NANOS = 30_000_000_000L;
    private static final long NANOS_A_SECOND = 1_000_000_000L;

    /** The game's: settling on macOS's OpenGL alone. */
    public static final PassTiming GAME = new PassTiming(System.getProperty("os.name", "")
        .toLowerCase(Locale.ROOT).startsWith("mac"));

    /** Whether the driver misreads a query begun on a busy GPU, so the GPU is settled first and only while read. */
    private final boolean settlingDriver;
    /** Whether the times have been read, and when last, by {@link System#nanoTime()}. */
    private boolean read;
    private long readAt;

    PassTiming(boolean settlingDriver) {
        this.settlingDriver = settlingDriver;
    }

    /** Notes that someone read the pass's times now. */
    public void read(long now) {
        read = true;
        readAt = now;
    }

    /** Ends the reading, so on macOS no frame is timed or settled until the times are read again. */
    public void stopReading() {
        read = false;
    }

    /** Whether a frame due to be timed now is timed. */
    public boolean times(long now) {
        return !settlingDriver || reading(now);
    }

    /** Whether the GPU is made to finish everything sent before a pass timed now. */
    public boolean settles(long now) {
        return settlingDriver && reading(now);
    }

    /**
     * What the status says of {@code pass} with no frame timed yet, read just now: on a driver timed only while read,
     * that the read started its timer, so a status asked again soon has times.
     */
    public String notTimedYet(String pass) {
        String untimed = pass + " not timed yet";
        return settlingDriver ? untimed + ": on macOS it is timed for "
            + READ_KEEPS_NANOS / NANOS_A_SECOND + " s after each status; ask again" : untimed;
    }

    private boolean reading(long now) {
        return read && now - readAt < READ_KEEPS_NANOS;
    }
}

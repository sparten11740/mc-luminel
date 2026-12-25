package dev.luminel.render;

import java.util.function.Supplier;

/**
 * Something the client keeps while frames need it and half a minute after, such as a grid round the camera, so that
 * lights coming and going find it ready rather than read again.
 */
final class KeptWhileNeeded<T> {
    /** How long it is kept after the last frame that needed it, in nanoseconds: half a minute. */
    static final long NANOS = 30_000_000_000L;

    private T held;
    private long lastNeeded;

    /** Notes that a frame at {@code now}, in nanoseconds, needs it: made by {@code make} if there is none. */
    T need(long now, Supplier<? extends T> make) {
        lastNeeded = now;
        if (held == null) {
            held = make.get();
        }
        return held;
    }

    /** It as kept at {@code now}, in nanoseconds: dropped once no frame has needed it for half a minute. */
    T at(long now) {
        if (now - lastNeeded > NANOS) {
            held = null;
        }
        return held;
    }

    /** Whether the frame at {@code now} needed it. */
    boolean neededAt(long now) {
        return lastNeeded == now;
    }

    /** It as kept, or null. */
    T get() {
        return held;
    }

    void drop() {
        held = null;
    }
}

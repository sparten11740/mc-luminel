package dev.luminel.render;

/**
 * When something the renderer holds only for lit frames, such as its copies of the main target, is freed: once no
 * frame has been lit for a while, and again only after it has been made for a lit frame since.
 */
final class FreedWhenIdle {
    /** How long it is kept after the last lit frame, in nanoseconds. */
    private final long keptNanos;
    private boolean held;
    private long lastLit;

    FreedWhenIdle(long keptNanos) {
        this.keptNanos = keptNanos;
    }

    /** Notes a lit frame at {@code now}, in nanoseconds, for which it is held. */
    void lit(long now) {
        held = true;
        lastLit = now;
    }

    /** Whether it is held: made for a lit frame and not freed since. */
    boolean held() {
        return held;
    }

    /** Whether it is to be freed at {@code now}, an unlit frame's time: held, and nothing lit for longer than kept. */
    boolean freeNow(long now) {
        if (held && now - lastLit > keptNanos) {
            held = false;
            return true;
        }
        return false;
    }
}

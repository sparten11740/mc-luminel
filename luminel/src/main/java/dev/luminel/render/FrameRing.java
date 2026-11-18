package dev.luminel.render;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Textures or targets a renderer writes a frame at a time in turn, so none is written while the GPU may still be
 * reading it for an earlier frame: a driver that will not write under a pass in flight makes the CPU wait for it.
 * Each is made as its turn first comes.
 *
 * @param <T> what is written in turn
 */
public final class FrameRing<T> {
    private final Object[] slots;
    private int turn = -1;

    /** A ring of that many, at least two. */
    public FrameRing(int depth) {
        if (depth < 2) {
            throw new IllegalArgumentException("a ring needs at least two to take turns: " + depth);
        }
        slots = new Object[depth];
    }

    /** The next in turn, made now if its turn has not come before, to be written this frame. */
    @SuppressWarnings("unchecked")
    public T next(Supplier<T> make) {
        turn = (turn + 1) % slots.length;
        if (slots[turn] == null) {
            slots[turn] = make.get();
        }
        return (T) slots[turn];
    }

    /** Hands every one made to {@code close} and forgets them, the turns starting over. */
    @SuppressWarnings("unchecked")
    public void clear(Consumer<T> close) {
        for (int at = 0; at < slots.length; at++) {
            if (slots[at] != null) {
                close.accept((T) slots[at]);
                slots[at] = null;
            }
        }
        turn = -1;
    }
}

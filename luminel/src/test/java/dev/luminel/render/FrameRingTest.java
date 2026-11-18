package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Textures written a frame at a time in turn: a frame never writes the one either of the frames before it wrote, which
 * the GPU may still be reading, and each is made once.
 */
class FrameRingTest {
    private int made;

    private Object make() {
        made++;
        return new Object();
    }

    @Test
    void noFrameWritesWhatEitherOfTheTwoBeforeItWrote() {
        FrameRing<Object> ring = new FrameRing<>(3);
        List<Object> written = new ArrayList<>();
        for (int frame = 0; frame < 30; frame++) {
            written.add(ring.next(this::make));
        }
        for (int frame = 2; frame < written.size(); frame++) {
            assertNotSame(written.get(frame - 1), written.get(frame), "frame " + frame + " and the one before");
            assertNotSame(written.get(frame - 2), written.get(frame), "frame " + frame + " and the one before that");
            if (frame >= 3) {
                assertSame(written.get(frame - 3), written.get(frame), "frame " + frame + " takes its turn again");
            }
        }
        assertEquals(3, made, "each made once");
    }

    @Test
    void clearedEveryOneIsClosedAndMadeAgainAsItsTurnComes() {
        FrameRing<Object> ring = new FrameRing<>(2);
        Object first = ring.next(this::make);
        ring.next(this::make);
        List<Object> closed = new ArrayList<>();
        ring.clear(closed::add);
        assertEquals(2, closed.size(), "both closed");
        assertNotSame(first, ring.next(this::make), "made anew after the clear");
        assertEquals(3, made);
    }

    @Test
    void aRingOfOneIsNoRing() {
        assertThrows(IllegalArgumentException.class, () -> new FrameRing<>(1));
    }
}

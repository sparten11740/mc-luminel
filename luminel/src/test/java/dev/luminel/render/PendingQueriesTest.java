package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A pass timer's queries are asked whether they are done only once a few frames old, oldest first. */
class PendingQueriesTest {
    @Test
    void aQueryIsFirstAskedAFewFramesAfterItEnded() {
        PendingQueries<String> pending = new PendingQueries<>();
        pending.add("first");
        for (int frame = 0; frame < PendingQueries.FRAMES_BEFORE_ASKED; frame++) {
            assertNull(pending.oldestToAsk(), "not asked " + frame + " frames on");
            pending.frame();
        }
        assertEquals("first", pending.oldestToAsk(), "asked once old enough");
    }

    @Test
    void theOldestIsAskedFirstAndANewerOneWaitsItsOwnFrames() {
        PendingQueries<String> pending = new PendingQueries<>();
        pending.add("first");
        pending.frame();
        pending.add("second");
        for (int frame = 1; frame < PendingQueries.FRAMES_BEFORE_ASKED; frame++) {
            pending.frame();
        }
        assertEquals("first", pending.removeOldest());
        assertNull(pending.oldestToAsk(), "the second is a frame younger");
        pending.frame();
        assertEquals("second", pending.oldestToAsk());
    }

    @Test
    void clearedEveryQueryIsReleased() {
        PendingQueries<String> pending = new PendingQueries<>();
        pending.add("first");
        pending.add("second");
        List<String> released = new ArrayList<>();
        pending.clear(released::add);
        assertEquals(List.of("first", "second"), released);
        assertNull(pending.oldestToAsk());
    }
}

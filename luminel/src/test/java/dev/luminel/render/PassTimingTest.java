package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * When the pass is timed and the GPU settled first: never settled but on macOS's OpenGL, and there only while someone
 * reads the times, so a player never pays for the measurement.
 */
class PassTimingTest {
    private static final long SECOND = 1_000_000_000L;
    private static final long START = 5_000 * SECOND;

    @Test
    void elsewhereEveryFrameDueIsTimedAndTheGpuNeverSettled() {
        PassTiming timing = new PassTiming(false);
        assertTrue(timing.times(START), "timed though nobody reads it");
        assertFalse(timing.settles(START), "never settled unread");
        timing.read(START);
        assertTrue(timing.times(START + SECOND), "timed while read");
        assertFalse(timing.settles(START + SECOND), "never settled while read");
    }

    @Test
    void onMacOsThePassIsTimedOnASettledGpuOnlyWhileItsTimesAreRead() {
        PassTiming timing = new PassTiming(true);
        assertFalse(timing.times(START), "untimed in play, before anyone reads it");
        assertFalse(timing.settles(START), "never settled in play");
        timing.read(START);
        assertTrue(timing.times(START + SECOND), "timed once read");
        assertTrue(timing.settles(START + SECOND), "on a settled GPU once read");
        long lapsed = START + PassTiming.READ_KEEPS_NANOS;
        assertFalse(timing.times(lapsed), "untimed once nobody has read it for a while");
        assertFalse(timing.settles(lapsed), "and no longer settled");
        timing.read(lapsed);
        assertTrue(timing.settles(lapsed + SECOND), "settled again as it is read again");
    }

    @Test
    void onMacOsAReadingStoppedTimesNoMoreFrames() {
        PassTiming timing = new PassTiming(true);
        timing.read(START);
        timing.stopReading();
        assertFalse(timing.times(START + SECOND), "untimed once the reading stops");
        assertFalse(timing.settles(START + SECOND), "and never settled");
    }

    @Test
    void aStatusBeforeAnyFrameIsTimedSaysToAskAgainWhereReadingStartsTheTimer() {
        assertEquals("pass not timed yet", new PassTiming(false).notTimedYet("pass"));
        assertEquals("pass not timed yet: on macOS it is timed for 30 s after each status; ask again",
            new PassTiming(true).notTimedYet("pass"));
    }
}

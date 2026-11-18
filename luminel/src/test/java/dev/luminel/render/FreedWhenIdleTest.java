package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The renderer's copies of the main target are freed once nothing has been lit for a while, and once only. */
class FreedWhenIdleTest {
    private static final long SECOND = 1_000_000_000L;
    private static final long START = 1_000 * SECOND;

    @Test
    void nothingHeldIsNeverFreed() {
        assertFalse(new FreedWhenIdle(5 * SECOND).freeNow(START + 60 * SECOND));
    }

    @Test
    void heldIsFreedOnceUnlitForLongerThanKeptAndAgainOnlyAfterAnotherLitFrame() {
        FreedWhenIdle copies = new FreedWhenIdle(5 * SECOND);
        copies.lit(START);
        assertFalse(copies.freeNow(START + 4 * SECOND), "kept a while");
        assertTrue(copies.freeNow(START + 6 * SECOND), "freed once idle");
        assertFalse(copies.freeNow(START + 7 * SECOND), "freed only the once");
        copies.lit(START + 8 * SECOND);
        assertFalse(copies.freeNow(START + 9 * SECOND), "made again for a lit frame and kept");
        assertTrue(copies.freeNow(START + 14 * SECOND), "freed again once idle");
    }
}

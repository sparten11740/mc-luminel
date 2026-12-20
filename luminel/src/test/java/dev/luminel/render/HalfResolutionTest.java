package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Our renderer shades at half the resolution by default and when held on, and at full only when held off. */
class HalfResolutionTest {
    @Test
    void byDefaultShadesAtHalf() {
        assertTrue(HalfResolution.AUTO.shadesHalf());
    }

    @Test
    void theSettingsHoldItEitherWay() {
        assertTrue(HalfResolution.ON.shadesHalf());
        assertFalse(HalfResolution.OFF.shadesHalf());
    }
}

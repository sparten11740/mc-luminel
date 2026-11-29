package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Which windows our renderer shades at half the resolution by default, and the settings that hold it either way. */
class HalfResolutionTest {
    @Test
    void byDefaultAFullHdWindowAndLargerShadeAtHalf() {
        assertTrue(HalfResolution.AUTO.at(1920, 1080));
        assertTrue(HalfResolution.AUTO.at(2560, 1440));
        assertTrue(HalfResolution.AUTO.at(3400, 1964));
    }

    @Test
    void byDefaultASmallerWindowShadesAtFull() {
        assertFalse(HalfResolution.AUTO.at(1708, 960));
        assertFalse(HalfResolution.AUTO.at(1680, 1050));
    }

    @Test
    void byDefaultTwoMillionPixelsExactlyShadeAtFullAndOneRowMoreAtHalf() {
        assertFalse(HalfResolution.AUTO.at(2000, 1000));
        assertTrue(HalfResolution.AUTO.at(2000, 1001));
    }

    @Test
    void theSettingsHoldItWhateverTheWindow() {
        assertTrue(HalfResolution.ON.at(854, 480));
        assertFalse(HalfResolution.OFF.at(3840, 2160));
    }
}

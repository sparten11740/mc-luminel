package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The API's version as a mod asks it: the Luminel running carries the version the build gives the library, its
 * major.minor, and so at least every version before it and none after; a version below 0 is refused.
 */
class VersionTest {
    /** The library's version as the build gives it, such as 0.1.0-alpha.0. */
    private static final String VERSION = System.getProperty("luminel.version");

    @Test
    void theLuminelRunningCarriesTheLibrarysMajorMinorAndEveryVersionBefore() {
        String[] numbers = VERSION.split("[.-]");
        int major = Integer.parseInt(numbers[0]);
        int minor = Integer.parseInt(numbers[1]);
        assertTrue(LuminelApi.atLeast(major, minor), VERSION);
        assertTrue(LuminelApi.atLeast(major, 0), VERSION);
        assertTrue(LuminelApi.atLeast(0, 0), VERSION);
        assertFalse(LuminelApi.atLeast(major, minor + 1), VERSION);
        assertFalse(LuminelApi.atLeast(major + 1, 0), VERSION);
    }

    @Test
    void aVersionBelowZeroIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> LuminelApi.atLeast(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> LuminelApi.atLeast(0, -1));
    }
}

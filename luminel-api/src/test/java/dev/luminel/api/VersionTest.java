package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.joml.Matrix4fc;
import org.junit.jupiter.api.Test;

/**
 * The API's version as a mod asks it: the Luminel running carries the version the build gives the library, in full
 * (none where a build left it out) and as its major.minor, and so at least every version before it, those below 0 too,
 * and none after.
 */
class VersionTest {
    /** The library's version as the build gives it, such as 1.0.0-alpha.1. */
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
    void everyVersionIsAtLeastOneBelowZero() {
        assertTrue(LuminelApi.atLeast(-1, 0));
        assertTrue(LuminelApi.atLeast(0, -1));
        assertTrue(LuminelApi.atLeast(Integer.MIN_VALUE, Integer.MAX_VALUE));
    }

    @Test
    void theFullVersionIsTheLibrarys() {
        assertEquals(Optional.of(VERSION), LuminelApi.version());
    }

    @Test
    void aBuildThatLeftTheVersionOutSaysNone() throws Exception {
        Path classes = Path.of(LuminelApi.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        assertTrue(Files.isDirectory(classes), "the API's classes apart from its resources: " + classes);
        URL joml = Matrix4fc.class.getProtectionDomain().getCodeSource().getLocation();
        try (URLClassLoader without = new URLClassLoader(new URL[] {classes.toUri().toURL(), joml},
            ClassLoader.getPlatformClassLoader())) {
            Object version = without.loadClass(LuminelApi.class.getName()).getMethod("version").invoke(null);
            assertEquals(Optional.empty(), version);
        }
    }
}

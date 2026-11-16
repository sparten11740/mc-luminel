package dev.luminel.compat;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Whether Veil's lights can draw Luminel's: only with Veil installed from 4.3 up to, not including, 5, the versions
 * whose light renderer the backend was built against, and never with Iris installed, shader pack or not, as Veil then
 * adds no buffers to light from; and whether Veil's own spot lights draw Luminel's, from 4.4.
 */
class VeilTest {
    @Test
    void versionsFromFourThreeUpToFiveAreSupported() {
        assertTrue(Veil.supported("4.3.0"));
        assertTrue(Veil.supported("4.3.2+mc1.21.1"));
        assertTrue(Veil.supported("4.5.2"));
        assertTrue(Veil.supported("4.12.0"));
    }

    @Test
    void versionsBeforeFourThreeFromFiveOnAndNoVersionAtAllAreNot() {
        assertFalse(Veil.supported("4.2.1"));
        assertFalse(Veil.supported("3.6.2"));
        assertFalse(Veil.supported("5.0.0"));
        assertFalse(Veil.supported("unknown"));
        assertFalse(Veil.supported("99999999999.1"));
    }

    @Test
    void installedInASupportedVersionWithoutIrisVeilIsUsable() {
        assertTrue(Veil.of(mods(Map.of(Veil.MOD_ID, "4.5.2"))).usable());
    }

    @Test
    void spotLightsAreVeilsOwnFromFourFour() {
        assertFalse(Veil.of(mods(Map.of(Veil.MOD_ID, "4.3.2+mc1.21.1"))).hasSpotLights());
        assertTrue(Veil.of(mods(Map.of(Veil.MOD_ID, "4.4.0"))).hasSpotLights());
        assertTrue(Veil.of(mods(Map.of(Veil.MOD_ID, "4.5.2"))).describe().contains("spot lights as cones"));
        assertFalse(Veil.of(mods(Map.of(Veil.MOD_ID, "5.0.0"))).hasSpotLights());
        assertFalse(Veil.of(mods(Map.of())).hasSpotLights());
    }

    @Test
    void irisInstalledEvenWithoutAPackLeavesVeilUnusable() {
        Veil veil = Veil.of(mods(Map.of(Veil.MOD_ID, "4.5.2", Iris.MOD_ID, "1.8.14")));
        assertFalse(veil.usable());
        assertTrue(veil.describe().contains("Iris"));
    }

    @Test
    void absentOrUnsupportedVeilIsUnusableAndSaysSo() {
        assertFalse(Veil.of(mods(Map.of())).usable());
        assertTrue(Veil.of(mods(Map.of())).describe().contains("absent"));
        Veil old = Veil.of(mods(Map.of(Veil.MOD_ID, "3.6.2")));
        assertFalse(old.usable());
        assertTrue(old.describe().contains("not supported"));
    }

    /** A mod list holding these mods at these versions. */
    private static InstalledMods mods(Map<String, String> versions) {
        return versions::get;
    }
}

package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Leases, which take a group's lights away when whatever keeps them alive stops renewing them: a lease of three ticks
 * clears its group on the third tick without a renewal, a renewal or the group's lights set anew starts it over, and
 * lights added after it ran out have a whole lease of their own.
 */
class LeasesTest {
    /** The lease the tests give, in ticks. */
    private static final int LEASE = 3;

    private LightRegistry registry;
    private LightGroup panel;

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        panel = LuminelApi.owner("mymod").group().lease(LEASE);
    }

    @Test
    void aLeaseNotRenewedClearsItsGroupWhenItRunsOut() {
        LightHandle strip = panel.add(PointLight.at(1, 2, 3));
        registry.tick();
        registry.tick();
        assertFalse(strip.removed());
        registry.tick();
        assertTrue(strip.removed());
    }

    @Test
    void renewingALeaseKeepsItsLights() {
        LightHandle strip = panel.add(PointLight.at(1, 2, 3));
        for (int tick = 0; tick < LEASE * 4; tick++) {
            registry.tick();
            panel.renew();
        }
        assertFalse(strip.removed());
    }

    @Test
    void settingTheGroupsLightsRenewsItsLease() {
        LightHandle strip = panel.add(PointLight.at(1, 2, 3));
        for (int tick = 0; tick < LEASE * 4; tick++) {
            registry.tick();
            panel.set(List.of(PointLight.at(1, 2, 3).colour(0xFF0000 >> tick % 3 * 8)));
        }
        assertFalse(strip.removed());
    }

    @Test
    void lightsAddedAfterALeaseRanOutHaveAWholeLease() {
        panel.add(PointLight.at(1, 2, 3));
        for (int tick = 0; tick < LEASE * 2; tick++) {
            registry.tick();
        }
        LightHandle again = panel.add(PointLight.at(1, 2, 3));
        registry.tick();
        registry.tick();
        assertFalse(again.removed());
        registry.tick();
        assertTrue(again.removed());
    }

    @Test
    void aGroupWithoutALeaseKeepsItsLights() {
        LightHandle lamp = LuminelApi.owner("mymod").group().add(PointLight.at(1, 2, 3));
        for (int tick = 0; tick < LEASE * 4; tick++) {
            registry.tick();
        }
        assertFalse(lamp.removed());
    }

    @Test
    void aLeaseOfNoTicksIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> panel.lease(0));
    }
}

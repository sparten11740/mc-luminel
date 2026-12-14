package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.HandleLightGroup;
import dev.luminel.api.KeyedLightGroup;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Leases: a lease of three ticks clears its group on the third tick without a renewal, counting no tick of a frozen
 * level; a renewal or any call placing a light (an add, a handle's set, every set and a flash) starts it over, lights
 * added after it ran out have a whole lease of their own, and one of fewer than one tick, or noLease, takes the lease
 * away.
 */
class LeasesTest {
    /** The lease the tests give, in ticks. */
    private static final int LEASE = 3;

    private LightRegistry registry;
    private HandleLightGroup panel;

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        panel = LuminelApi.owner("mymod").newHandleGroup().lease(LEASE);
    }

    @Test
    void emptyingAKeptGroupStillLetsItsLeaseReleaseTheKey() {
        Object key = new Object();
        Object level = new Object();
        TestEngine.enterLevel(level);
        LightOwner owner = LuminelApi.owner("mymod");
        LightGroup group = owner.groupFor(key, level).lease(2).follow((tick, pose) -> key != null);
        group.set(List.of(PointLight.at(1, 2, 3)));
        group.set(List.of());
        registry.tick(true);
        assertEquals(Optional.of(group), owner.existingGroup(key));
        registry.tick(true);
        assertEquals(Optional.empty(), owner.existingGroup(key));
    }

    @Test
    void aLeaseNotRenewedClearsItsGroupWhenItRunsOut() {
        LightHandle strip = panel.add(PointLight.at(1, 2, 3));
        registry.tick(true);
        registry.tick(true);
        assertFalse(strip.removed());
        registry.tick(true);
        assertTrue(strip.removed());
    }

    @Test
    void aLeaseHoldsWhileTheLevelIsFrozenAndItsLightsStillFadeIn() {
        LightHandle strip = panel.add(PointLight.at(1, 2, 3));
        TestEngine.frame(registry, 8, 0F);
        for (int tick = 0; tick < LEASE * 4; tick++) {
            registry.tick(false);
            TestEngine.frame(registry, 8, 1F);
        }
        assertFalse(strip.removed(), "the tickers that renew it stop with the level");
        assertEquals(1F, TestEngine.frame(registry, 8, 1F).get(0).fade(), "while the client's ticks still run");
        registry.tick(true);
        registry.tick(true);
        registry.tick(true);
        assertTrue(strip.removed(), "and it runs out once the level runs again");
    }

    @Test
    void renewingALeaseKeepsItsLights() {
        LightHandle strip = panel.add(PointLight.at(1, 2, 3));
        for (int tick = 0; tick < LEASE * 4; tick++) {
            registry.tick(true);
            panel.renew();
        }
        assertFalse(strip.removed());
    }

    @Test
    void settingAHandlesLightRenewsItsGroupsLease() {
        LightHandle strip = panel.add(PointLight.at(1, 2, 3));
        for (int tick = 0; tick < LEASE * 4; tick++) {
            registry.tick(true);
            strip.set(PointLight.at(1, 2, 3).color(0xFF0000 >> tick % 3 * 8));
        }
        assertFalse(strip.removed());
    }

    @Test
    void addingALightRenewsTheLeaseForTheGroupsEarlierLights() {
        LightHandle first = panel.add(PointLight.at(1, 2, 3));
        for (int tick = 0; tick < LEASE * 4; tick++) {
            registry.tick(true);
            panel.add(PointLight.at(tick, 0, 0)).remove();
        }
        assertFalse(first.removed());
    }

    @Test
    void flashingRenewsTheLeaseForTheGroupsLights() {
        LightHandle lamp = panel.add(PointLight.at(1, 2, 3));
        for (int tick = 0; tick < LEASE * 4; tick++) {
            registry.tick(true);
            panel.flash(PointLight.at(5, 0, 0), 1);
        }
        assertFalse(lamp.removed());
    }

    @Test
    void everySetOfAGroupRenewsItsLease() {
        LightGroup strip = LuminelApi.owner("mymod").newGroup().lease(LEASE);
        KeyedLightGroup<String> run = LuminelApi.owner("mymod").<String>newKeyedGroup().lease(LEASE);
        for (int tick = 0; tick < LEASE * 4; tick++) {
            registry.tick(true);
            strip.set(tick % 2 == 0 ? PointLight.at(1, 2, 3) : PointLight.at(1, 2, 4));
            run.set(Map.of("a", PointLight.at(4, 2, 3).intensity(tick % 2 == 0 ? 1F : 0.5F)));
        }
        assertEquals(2, registry.count(), "both kept");
        strip.set(List.of(PointLight.at(1, 2, 3)));
        for (int tick = 0; tick < LEASE; tick++) {
            registry.tick(true);
        }
        assertEquals(0, registry.count(), "both gone a lease after their last set");
    }

    @Test
    void lightsAddedAfterALeaseRanOutHaveAWholeLease() {
        panel.add(PointLight.at(1, 2, 3));
        for (int tick = 0; tick < LEASE * 2; tick++) {
            registry.tick(true);
        }
        LightHandle again = panel.add(PointLight.at(1, 2, 3));
        registry.tick(true);
        registry.tick(true);
        assertFalse(again.removed());
        registry.tick(true);
        assertTrue(again.removed());
    }

    @Test
    void aGroupWithoutALeaseKeepsItsLights() {
        LightHandle lamp = LuminelApi.owner("mymod").newHandleGroup().add(PointLight.at(1, 2, 3));
        for (int tick = 0; tick < LEASE * 4; tick++) {
            registry.tick(true);
        }
        assertFalse(lamp.removed());
    }

    @Test
    void aLeaseOfFewerThanOneTickTakesTheLeaseAway() {
        LightHandle strip = panel.add(PointLight.at(1, 2, 3));
        panel.lease(0);
        for (int tick = 0; tick < LEASE * 4; tick++) {
            registry.tick(true);
        }
        assertFalse(strip.removed(), "kept as a group without a lease");
        panel.lease(LEASE);
        panel.lease(-1);
        for (int tick = 0; tick < LEASE * 4; tick++) {
            registry.tick(true);
        }
        assertFalse(strip.removed());
        panel.lease(LEASE).noLease();
        for (int tick = 0; tick < LEASE * 4; tick++) {
            registry.tick(true);
        }
        assertFalse(strip.removed(), "noLease drops the lease given");
        assertTrue(panel.leaseTicks().isEmpty());
    }
}

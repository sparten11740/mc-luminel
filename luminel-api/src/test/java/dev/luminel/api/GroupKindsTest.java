package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.testkit.TestLuminel;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The three kinds of group as a mod meets them: a handle says how its light fared and whether it is in sight; a
 * group reads back the settings given, Luminel's defaults until then; and an owner flashes a light without a group of
 * the mod's, in world space at normal priority with shadows and no lease.
 */
@Tag("startsApi")
class GroupKindsTest {
    private static final PointLight LAMP = PointLight.at(0.5, 64.5, 0.5);

    private final LightOwner owner = LuminelApi.owner("kinds-mod");
    private TestLuminel luminel;

    @BeforeEach
    void start() {
        luminel = TestLuminel.start().status(TestLuminel.Status.ownRenderer());
    }

    @Test
    void aHandleSaysHowItsLightFaredAndWhetherItIsInSight() {
        LightHandle lamp = owner.newHandleGroup().add(LAMP);
        assertEquals(LightState.NEW, lamp.state());
        assertFalse(lamp.inSight());
        luminel.frame();
        assertEquals(LightState.DRAWN, lamp.state());
        assertTrue(lamp.inSight());
        lamp.remove();
        assertEquals(LightState.NONE, lamp.state(), "removed");
        assertFalse(lamp.inSight());
    }

    @Test
    void aGroupReadsBackItsSettingsLuminelsDefaultsUntilGiven() {
        HandleLightGroup lamps = owner.newHandleGroup();
        assertEquals(LightPriority.NORMAL, lamps.priority());
        assertEquals(Optional.empty(), lamps.pose());
        assertEquals(OptionalInt.empty(), lamps.leaseTicks());
        assertTrue(lamps.shadows());
        assertTrue(lamps.smooth());
        PoseSource still = (partialTick, localToWorld) -> true;
        lamps.priority(LightPriority.HIGH).follow(still).lease(20).shadows(false).smooth(false);
        assertEquals(LightPriority.HIGH, lamps.priority());
        assertEquals(Optional.of(still), lamps.pose());
        assertEquals(OptionalInt.of(20), lamps.leaseTicks());
        assertFalse(lamps.shadows());
        assertFalse(lamps.smooth());
        assertEquals(OptionalInt.empty(), lamps.noLease().leaseTicks());
        assertEquals(OptionalInt.empty(), lamps.lease(0).leaseTicks(), "a lease under a tick is none");
        assertEquals(Optional.empty(), lamps.follow(null).pose(), "null puts it back in world coordinates");
    }

    @Test
    void anOwnerFlashesALightInWorldSpaceAtNormalPriorityWithShadowsAndNoLease() {
        owner.flash(LAMP, 5);
        assertEquals("flash 5 " + LAMP, luminel.calls().get(luminel.calls().size() - 1));
        List<AbstractLightGroup> groups = luminel.groups(owner);
        assertEquals(1, groups.size());
        assertEquals(List.of(LAMP), luminel.flashes(groups.get(0)));
        assertEquals(TestLuminel.Settings.defaults(), luminel.settings(groups.get(0)));
        luminel.tick(5);
        assertEquals(List.of(), luminel.flashes(groups.get(0)), "gone once its ticks passed");
    }
}

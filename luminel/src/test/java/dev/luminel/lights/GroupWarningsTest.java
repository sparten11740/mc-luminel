package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.KeyedLightGroup;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightKey;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.PoseSource;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * What the registry tells a mod once: a group let go with lights and no lease; a key one of its groups let go by a set
 * and set in another where they don't both share keys, its new light in a block of the old one's; a waiting light that
 * can't pass, the groups unlike in the way named; a light standing in placed in a posed group or flashed; and a key
 * whose hash changed after it was set, whose light is still taken away. Each is said once for the mod, and the ways
 * that are fine say nothing.
 */
class GroupWarningsTest {
    private static final PointLight LAMP = PointLight.at(1.5, 2.5, 3.5);
    /** How many times the collector is asked to run, a tick between, before a group still there counts as held. */
    private static final int COLLECTIONS = 20;
    private static final long BETWEEN_COLLECTIONS_MS = 10;

    private final LightOwner owner = LuminelApi.owner("warned-mod");
    private LightRegistry registry;

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
    }

    @Test
    void aGroupLetGoWithLightsAndNoLeaseIsLoggedOnce() throws InterruptedException {
        letGoOf(owner.newGroup().lease(100));
        letGoOf(owner.newGroup());
        assertTrue(afterCollecting(() -> tally().litLetGoLogged), "the unleased one");
        assertEquals(2, registry.count(), "its lights stay");
    }

    @Test
    void aGroupLetGoLeasedClearedOrOnlyFlashingSaysNothing() throws InterruptedException {
        List<WeakReference<LightGroup>> groups = List.of(letGoOf(owner.newGroup().lease(100)),
            clearedAndLetGo(owner.newGroup()), flashedAndLetGo(owner.newGroup()));
        assertTrue(afterCollecting(() -> groups.stream().allMatch(group -> group.get() == null)), "collected");
        registry.tick(true);
        assertFalse(tally().litLetGoLogged);
    }

    @Test
    void aKeySetInAGroupNotSharingKeysWhileAnotherLetItGoIsLoggedOnce() {
        KeyedLightGroup<String> from = owner.newKeyedGroup();
        KeyedLightGroup<String> to = owner.newKeyedGroup();
        from.set(Map.of("a", LAMP));
        from.set(Map.of());
        from.set(Map.of("a", LAMP));
        assertFalse(tally().unsharedLogged, "set again in its own group");
        from.set(Map.of());
        to.set(Map.of("a", LAMP));
        assertTrue(tally().unsharedLogged);
    }

    @Test
    void aKeyReusedElsewhereInAnUnrelatedGroupSaysNothing() {
        KeyedLightGroup<String> from = owner.newKeyedGroup();
        KeyedLightGroup<String> to = owner.newKeyedGroup();
        from.set(Map.of("a", LAMP));
        from.set(Map.of());
        to.set(Map.of("a", PointLight.at(2.5, 2.5, 3.5)));
        assertFalse(tally().unsharedLogged, "in the next block");
        from.set(Map.of("b", LAMP));
        from.set(Map.of());
        to.set(Map.of("b", LAMP));
        assertTrue(tally().unsharedLogged, "in the same block");
    }

    @Test
    void aKeyReusedWhereBlocksHaveNoNumbersSaysNothing() {
        KeyedLightGroup<String> from = owner.newKeyedGroup();
        KeyedLightGroup<String> to = owner.newKeyedGroup();
        from.set(Map.of("a", LAMP, "b", LAMP));
        from.set(Map.of());
        PointLight wrapped = PointLight.at(1.5, 4098.5, 3.5);
        to.set(Map.of("a", wrapped));
        assertFalse(tally().unsharedLogged, "4096 blocks up, where y's number wraps");
        to.set(Map.of("a", wrapped, "b", PointLight.at(2147483647.5, 2.5, 3.5)));
        assertFalse(tally().unsharedLogged, "at the last x an int holds");
    }

    @Test
    void aKeyReusedUnderAnotherPoseSaysNothingAndUnderTheSameIsLogged() {
        PoseSource one = (partialTick, localToWorld) -> true;
        PoseSource other = (partialTick, localToWorld) -> true;
        KeyedLightGroup<String> from = owner.<String>newKeyedGroup().follow(one);
        KeyedLightGroup<String> elsewhere = owner.<String>newKeyedGroup().follow(other);
        KeyedLightGroup<String> alongside = owner.<String>newKeyedGroup().follow(one);
        from.set(Map.of("a", LAMP));
        from.set(Map.of());
        elsewhere.set(Map.of("a", LAMP));
        assertFalse(tally().unsharedLogged, "under another pose");
        from.set(Map.of("b", LAMP));
        from.set(Map.of());
        alongside.set(Map.of("b", LAMP));
        assertTrue(tally().unsharedLogged, "under the same pose");
    }

    @Test
    void aKeyReusedWhereAClearedGroupsLightFadesSaysNothing() {
        KeyedLightGroup<String> gone = owner.newKeyedGroup();
        KeyedLightGroup<String> hung = owner.newKeyedGroup();
        gone.set(Map.of("a", LAMP));
        gone.clear();
        hung.set(Map.of("a", LAMP));
        assertFalse(tally().unsharedLogged, "a sign taken down, another hung in its place");
        gone.set(Map.of("b", LAMP));
        gone.clear();
        gone.set(Map.of("b", LAMP));
        gone.set(Map.of());
        hung.set(Map.of("a", LAMP, "b", LAMP));
        assertTrue(tally().unsharedLogged, "taken back after the clear, then let go by a set");
    }

    @Test
    void aKeyPassingBetweenGroupsSharingKeysSaysNothing() {
        KeyedLightGroup<String> from = owner.<String>newKeyedGroup().shareKeys(true);
        KeyedLightGroup<String> to = owner.<String>newKeyedGroup().shareKeys(true);
        from.set(Map.of("a", LAMP));
        from.set(Map.of());
        to.set(Map.of("a", LAMP));
        assertFalse(tally().unsharedLogged);
        assertFalse(tally().unlikeLogged);
    }

    @Test
    void aWaitingLightThatCannotPassIsLoggedOnceNamingHowTheGroupsDiffer() {
        KeyedLightGroup<String> from = owner.<String>newKeyedGroup().shareKeys(true);
        KeyedLightGroup<String> to = owner.<String>newKeyedGroup().shareKeys(true).shadows(false);
        from.set(Map.of("a", LAMP));
        from.set(Map.of());
        to.set(Map.of("a", LAMP));
        assertTrue(tally().unlikeLogged);
        assertEquals("one has shadows and the other not", registry.recordOf(from).unlikeness(registry.recordOf(to),
            "a"));
        PoseSource one = (partialTick, localToWorld) -> true;
        PoseSource other = (partialTick, localToWorld) -> true;
        KeyedLightGroup<LightKey> first = owner.<LightKey>newKeyedGroup().shareKeys(true).follow(one);
        KeyedLightGroup<LightKey> second = owner.<LightKey>newKeyedGroup().shareKeys(true).follow(other);
        first.set(LightKey.byPlace(List.of(LAMP)));
        second.set(LightKey.byPlace(List.of(LAMP)));
        assertEquals("they follow different pose objects, and the key is a place (LightKey)",
            registry.recordOf(first).unlikeness(registry.recordOf(second), LightKey.at(LAMP)));
        assertNull(registry.recordOf(first).unlikeness(registry.recordOf(second), "a"), "a key of the mod's own");
    }

    @Test
    void aLightStandingInPlacedInAPosedGroupIsLoggedOnce() {
        owner.newHandleGroup().add(LAMP.standsIn(true));
        assertFalse(tally().posedStandInLogged, "in world space, it stands in");
        owner.flash(LAMP.standsIn(true), 2);
        assertFalse(tally().posedStandInLogged, "a flash is logged apart");
        owner.newHandleGroup().follow((partialTick, localToWorld) -> true).add(LAMP.standsIn(true));
        assertTrue(tally().posedStandInLogged, "though a flash was logged first");
    }

    @Test
    void aLightStandingInFlashedIsLoggedOnce() {
        owner.flash(LAMP, 2);
        assertFalse(tally().flashStandInLogged);
        owner.newHandleGroup().follow((partialTick, localToWorld) -> true).add(LAMP.standsIn(true));
        assertFalse(tally().flashStandInLogged, "a posed group is logged apart");
        owner.flash(LAMP.standsIn(true), 2);
        assertTrue(tally().flashStandInLogged, "though a posed group was logged first");
    }

    @Test
    void aKeyWhoseHashChangedIsLoggedOnceAndItsLightStillTakenAway() {
        KeyedLightGroup<List<String>> group = owner.newKeyedGroup();
        List<String> key = new ArrayList<>();
        group.set(Map.of(key, LAMP));
        key.add("its hash changed");
        group.set(Map.of());
        assertTrue(tally().keyHashLogged);
        assertTrue(registry.recordOf(group).byKey.isEmpty(), "found among them all and taken away");
    }

    /** The registry's tally of the test's owner. */
    private LightRegistry.Tally tally() {
        return registry.tallies().get(owner);
    }

    /** Lights the group, then lets go of it, which the reference tells. */
    private static WeakReference<LightGroup> letGoOf(LightGroup group) {
        group.set(LAMP);
        return new WeakReference<>(group);
    }

    /** Lights the group and clears it, then lets go of it. */
    private static WeakReference<LightGroup> clearedAndLetGo(LightGroup group) {
        group.set(LAMP);
        group.clear();
        return new WeakReference<>(group);
    }

    /** Flashes a light in the group, then lets go of it. */
    private static WeakReference<LightGroup> flashedAndLetGo(LightGroup group) {
        group.flash(LAMP, 100);
        return new WeakReference<>(group);
    }

    /** Runs the collector, with a tick after each run, until the check holds or enough runs pass; whether it held. */
    private boolean afterCollecting(BooleanSupplier check) throws InterruptedException {
        for (int run = 0; run < COLLECTIONS && !check.getAsBoolean(); run++) {
            System.gc();
            Thread.sleep(BETWEEN_COLLECTIONS_MS);
            registry.tick(true);
        }
        return check.getAsBoolean();
    }
}

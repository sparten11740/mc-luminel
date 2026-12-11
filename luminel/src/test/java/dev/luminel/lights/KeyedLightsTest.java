package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.HandleLightGroup;
import dev.luminel.api.KeyedLightGroup;
import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightKey;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightPriority;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.PoseSource;
import dev.luminel.api.SegmentLight;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.joml.Matrix4d;
import org.junit.jupiter.api.Test;

/**
 * Lights kept by key: a key given again keeps its light whatever the map's order; a light taken away waits under its
 * key, through any number of ticks until the next frame, for a set of the key in its group or, where both share keys,
 * in another of the owner's groups alike in shadows and pose, to continue it with its fade and stand-in blocks, by
 * place as well from other corners and the other way round; a light another group holds is never taken; a group
 * sharing keys sees the fade of a light waiting under a key it holds none for, at the fade the frame will draw; a light
 * the take-over at the frame drops waits no longer; a light let go while resting stands in for none; one passed on
 * takes its new group's priority, easing and pose, by place only under the same pose; a key set not smooth keeps its
 * light, drawn as set; a key given a new count keeps its light and eases the count; a take counts against the owner's
 * most kept and a light waiting does not; groups sharing no keys never pass lights; and leaving the level leaves none
 * waiting.
 */
class KeyedLightsTest {
    /** The lights the tests' backend takes at once. */
    private static final int ROOMY = 64;
    /** The key the tests pass between groups, as a mod's record of a piece's place would be. */
    private static final Piece KEY = new Piece(4, 64, 0);
    /** A strip standing in for the blocks it lies in, over five blocks along x. */
    private static final Light STRIP = SegmentLight.between(4, 64.5, 0.5, 9, 64.5, 0.5).color(0xFF3030).reach(12)
        .standsIn(true);

    private final LightRegistry registry = TestEngine.freshRegistry();
    private final LightOwner owner = LuminelApi.owner("keyed-mod");

    /** A key as a mod gives one: a value compared by its fields, never changed. */
    private record Piece(int x, int y, int z) {
    }

    @Test
    void aKeyGivenAgainKeepsItsLightWhateverTheMapsOrder() {
        KeyedLightGroup<Object> group = owner.newKeyedGroup();
        Map<Object, Light> forward = new LinkedHashMap<>();
        Map<Object, Light> backward = new LinkedHashMap<>();
        for (int piece = 0; piece < 4; piece++) {
            forward.put(new Piece(piece, 0, 0), PointLight.at(piece, 0, 0));
            backward.put(new Piece(3 - piece, 0, 0), PointLight.at(3 - piece, 0, 0));
        }
        group.set(forward);
        settle();
        List<PlacedLight> before = List.copyOf(lightsOf(group).values());
        group.set(backward);
        group.set(forward);
        group.set(backward);
        TestEngine.tickAndFrame(registry, ROOMY);
        for (PlacedLight placed : before) {
            assertSame(placed, lightsOf(group).get(placed.key), "the same light for " + placed.key);
            assertEquals(((Piece) placed.key).x(), placed.x1(), "where its key's light lies");
            assertEquals(1F, placed.fade(), "never faded");
        }
        assertEquals(1F, group.visibility(new Piece(2, 0, 0)));
    }

    @Test
    void aLightPassedInATickToAGroupSharingKeysIsTheSameLightAtItsFade() {
        KeyedLightGroup<Object> from = owner.newKeyedGroup().shareKeys(true);
        KeyedLightGroup<Object> to = owner.newKeyedGroup().shareKeys(true);
        from.set(Map.of(KEY, STRIP));
        settle();
        PlacedLight passed = lightsOf(from).get(KEY);
        from.set(Map.of());
        to.set(Map.of(KEY, STRIP.color(0x30FF30)));
        assertTrue(to.continued(KEY));
        List<? extends DrawnLight> drawn = TestEngine.frame(registry, ROOMY, 0.5F);
        assertSame(passed, lightsOf(to).get(KEY));
        assertEquals(List.of(passed), drawn, "one light, never two crossing");
        assertEquals(1F, passed.fade());
        assertEquals(0F, from.visibility(KEY), "a light another group holds is not reported");
        to.set(Map.of(KEY, STRIP));
        assertFalse(to.continued(KEY), "true only for the set that took it");
    }

    @Test
    void aStripPassedByPlaceFromOtherCornersTheOtherWayRoundIsTheSameLightEasedNowhere() {
        KeyedLightGroup<Object> from = owner.newKeyedGroup().shareKeys(true);
        KeyedLightGroup<Object> to = owner.newKeyedGroup().shareKeys(true);
        SegmentLight running = SegmentLight.between(4, 64.5, 0.5, 9, 64.5, 0.5).colors(0xFF3030, 0x3030FF).reach(12)
            .standsIn(true);
        from.set(LightKey.byPlace(List.of(running)));
        settle();
        PlacedLight passed = registry.recordOf(from).lights.get(0);
        int version = registry.standInVersion();
        from.set(LightKey.byPlace(List.of()));
        SegmentLight otherWay = SegmentLight.between((7 + 2.1) - 0.1, 64.5, 0.5, (3 + 1.1) - 0.1, 64.5, 0.5)
            .colors(0x3030FF, 0xFF3030).reach(12).standsIn(true);
        to.set(LightKey.byPlace(List.of(otherWay)));
        assertTrue(to.continued(LightKey.at(otherWay)));
        assertSame(passed, registry.recordOf(to).lights.get(0));
        registry.tick(true);
        TestEngine.frame(registry, ROOMY, 0.5F);
        assertEquals(4, passed.x1(), 1e-9, "its first end where it lay");
        assertEquals(0xFF3030, passed.color(), "red where red was, nothing eased");
        assertEquals(0x3030FF, passed.endColor());
        assertEquals(version, registry.standInVersion(), "the blocks stood in for never changed");
    }

    @Test
    void aGroupByPlaceWhoseEveryLightMovesEachSetForASecondIsLoggedOnce() {
        KeyedLightGroup<Object> moving = owner.newKeyedGroup();
        KeyedLightGroup<Object> ownKeys = owner.newKeyedGroup();
        KeyedLightGroup<Object> partly = owner.newKeyedGroup();
        for (int set = 0; set <= LightRegistry.MOVING_SETS; set++) {
            assertFalse(set > 0 && registry.recordOf(moving).movingLogged, "set " + set);
            moving.set(LightKey.byPlace(List.of(PointLight.at(set, 0, 0))));
            ownKeys.set(Map.of(new Piece(set, 0, 0), PointLight.at(set, 0, 0)));
            partly.set(LightKey.byPlace(List.of(PointLight.at(0, 5, 0), PointLight.at(set, 5, 0))));
            registry.tick(true);
        }
        assertTrue(registry.recordOf(moving).movingLogged, "a second of sets keeping none of its places");
        assertFalse(registry.recordOf(ownKeys).movingLogged, "keyed by the mod, who may move them");
        assertFalse(registry.recordOf(partly).movingLogged, "a place kept");
    }

    @Test
    void aStripStandingInPassedOnStandsInForTheSameBlocksWithoutAChange() {
        KeyedLightGroup<Object> from = owner.newKeyedGroup().shareKeys(true);
        KeyedLightGroup<Object> to = owner.newKeyedGroup().shareKeys(true);
        from.set(Map.of(KEY, STRIP));
        settle();
        long[] blocks = lightsOf(from).get(KEY).standInBlocks();
        int version = registry.standInVersion();
        from.set(Map.of());
        to.set(Map.of(KEY, STRIP));
        settle();
        assertEquals(version, registry.standInVersion(), "the blocks stood in for never changed");
        assertArrayEquals(blocks, lightsOf(to).get(KEY).standInBlocks());
        KeyedLightGroup<Object> unseen = owner.newKeyedGroup().shareKeys(true);
        Piece placedJustNow = new Piece(4, 64, 8);
        Light elsewhere = SegmentLight.between(4, 64.5, 8.5, 9, 64.5, 8.5).reach(12).standsIn(true);
        unseen.set(Map.of(placedJustNow, elsewhere));
        version = registry.standInVersion();
        unseen.set(Map.of());
        to.set(Map.of(KEY, STRIP, placedJustNow, elsewhere));
        assertTrue(to.continued(placedJustNow));
        assertEquals(version, registry.standInVersion(), "passed on before any frame drew it, its blocks kept too");
    }

    @Test
    void passedByIndexToAGroupListingAnotherLightAfterItTheLightsMoveAndTheBlocksChange() {
        LightGroup from = owner.newGroup();
        LightGroup to = owner.newGroup();
        Light other = SegmentLight.between(4, 64.5, 4.5, 9, 64.5, 4.5).color(0x3030FF).reach(12).standsIn(true);
        from.set(List.of(STRIP));
        to.set(List.of(other));
        settle();
        int version = registry.standInVersion();
        from.set(List.of());
        to.set(List.of(STRIP, other));
        settle();
        assertNotEquals(version, registry.standInVersion(), "what keys keep from changing");
    }

    @Test
    void twoGroupsHoldingAKeyKeepTheirOwnLightsTickAfterTick() {
        KeyedLightGroup<Object> first = owner.newKeyedGroup().shareKeys(true);
        KeyedLightGroup<Object> second = owner.newKeyedGroup().shareKeys(true);
        first.set(Map.of(KEY, STRIP));
        second.set(Map.of(KEY, STRIP));
        PlacedLight firsts = lightsOf(first).get(KEY);
        PlacedLight seconds = lightsOf(second).get(KEY);
        assertNotSame(firsts, seconds);
        for (int tick = 0; tick < 40; tick++) {
            first.set(Map.of(KEY, STRIP));
            second.set(Map.of(KEY, STRIP));
            TestEngine.tickAndFrame(registry, ROOMY);
            assertSame(firsts, lightsOf(first).get(KEY), "tick " + tick);
            assertSame(seconds, lightsOf(second).get(KEY), "tick " + tick);
            assertFalse(first.continued(KEY) || second.continued(KEY), "tick " + tick);
        }
    }

    @Test
    void aLightTakenAwayWaitsThroughCatchUpTicksUntilTheNextFrame() {
        KeyedLightGroup<Object> from = owner.newKeyedGroup().shareKeys(true);
        KeyedLightGroup<Object> to = owner.newKeyedGroup().shareKeys(true);
        from.set(Map.of(KEY, STRIP));
        settle();
        PlacedLight passed = lightsOf(from).get(KEY);
        from.set(Map.of());
        for (int tick = 0; tick < 5; tick++) {
            registry.tick(true);
        }
        to.set(Map.of(KEY, STRIP));
        assertTrue(to.continued(KEY));
        assertSame(passed, lightsOf(to).get(KEY));
        assertEquals(List.of(passed), TestEngine.frame(registry, ROOMY, 0F));
        assertEquals(1F, passed.fade(), "no dip, however many ticks passed");
    }

    @Test
    void aGroupSharingKeysSeesTheFadeOfALightWaitingUnderAKeyItHoldsNoneFor() {
        KeyedLightGroup<Object> from = owner.newKeyedGroup().shareKeys(true);
        KeyedLightGroup<Object> to = owner.newKeyedGroup().shareKeys(true);
        KeyedLightGroup<Object> apart = owner.newKeyedGroup();
        KeyedLightGroup<Object> unlike = owner.newKeyedGroup().shareKeys(true).shadows(false);
        from.set(Map.of(KEY, STRIP));
        to.set(Map.of(new Piece(0, 0, 0), PointLight.at(0, 0, 0)));
        apart.set(Map.of(new Piece(0, 0, 0), PointLight.at(0, 0, 0)));
        settle();
        assertEquals(0F, to.visibility(KEY), "a light another group holds is not reported");
        PlacedLight released = lightsOf(from).get(KEY);
        from.set(Map.of());
        assertEquals(1F, to.visibility(KEY), "the light let go, at its fade");
        assertEquals(1F, owner.newKeyedGroup().shareKeys(true).visibility(KEY), "and to a group yet to be lit");
        registry.tick(true);
        TestEngine.timerAt(0.5F);
        float foreseen = to.visibility(KEY);
        TestEngine.frame(registry, ROOMY, 0.5F);
        assertEquals(released.fade(), foreseen, "the fade the frame then draws it at, fading out");
        float fading = to.visibility(KEY);
        assertTrue(fading > 0F && fading < 1F, "fading out: " + fading);
        assertEquals(0F, apart.visibility(KEY), "a group sharing no keys could not continue it");
        assertEquals(0F, unlike.visibility(KEY), "nor one unlike in shadows");
        settle();
        assertEquals(0F, to.visibility(KEY), "faded out, it waits no longer");
    }

    @Test
    void aLightTheTakeOverAtTheFrameDropsWaitsNoLonger() {
        KeyedLightGroup<Object> from = owner.newKeyedGroup().shareKeys(true);
        LightGroup apart = owner.newGroup();
        KeyedLightGroup<Object> to = owner.newKeyedGroup().shareKeys(true);
        from.set(Map.of(KEY, STRIP));
        settle();
        PlacedLight dropped = lightsOf(from).get(KEY);
        from.set(Map.of());
        apart.set(List.of(STRIP));
        List<? extends DrawnLight> drawn = TestEngine.frame(registry, ROOMY, 0F);
        assertEquals(1, drawn.size(), "the light placed lying alike took the place of the one let go");
        assertNotSame(dropped, drawn.get(0));
        to.set(Map.of(KEY, STRIP));
        assertFalse(to.continued(KEY));
        assertNotSame(dropped, lightsOf(to).get(KEY));
    }

    @Test
    void aTakeCountsAgainstTheOwnersMostKeptAndALightWaitingDoesNot() {
        HandleLightGroup many = owner.newHandleGroup();
        List<LightHandle> handles = new ArrayList<>();
        for (int light = 0; light < LightRegistry.MOST_KEPT_PER_OWNER - 1; light++) {
            handles.add(many.add(PointLight.at(light, 0, 0)));
        }
        KeyedLightGroup<Object> from = owner.newKeyedGroup().shareKeys(true);
        KeyedLightGroup<Object> to = owner.newKeyedGroup().shareKeys(true);
        from.set(Map.of(KEY, STRIP));
        assertEquals(LightRegistry.MOST_KEPT_PER_OWNER, registry.count());
        from.set(Map.of());
        assertEquals(LightRegistry.MOST_KEPT_PER_OWNER - 1, registry.count(), "a light waiting is not counted");
        assertFalse(many.add(PointLight.at(-1, 0, 0)).removed());
        to.set(Map.of(KEY, STRIP));
        assertTrue(lightsOf(to).isEmpty(), "refused at the most kept");
        assertEquals(1, Inspection.owners(registry).get(0).refused());
        handles.get(0).remove();
        to.set(Map.of(KEY, STRIP));
        assertTrue(to.continued(KEY), "taken once there is room");
    }

    @Test
    void aLightLetGoWhileItsBlocksRestStandsInForNoneAsItFades() {
        KeyedLightGroup<Object> from = owner.newKeyedGroup().shareKeys(true);
        from.set(Map.of(KEY, STRIP));
        settle();
        from.set(Map.of(KEY, shifted(1)));
        TestEngine.tickAndFrame(registry, ROOMY);
        from.set(Map.of(KEY, shifted(2)));
        for (int tick = 0; tick < StandInPlaces.SETTLE_TICKS - 2; tick++) {
            TestEngine.tickAndFrame(registry, ROOMY);
        }
        assertEquals(0, lightsOf(from).get(KEY).standInBlocks().length, "moved twice in a second, resting");
        int version = registry.standInVersion();
        from.set(Map.of());
        settle();
        assertEquals(version, registry.standInVersion(), "it never stood in again while it faded out");
    }

    @Test
    void aLightPassedOnTakesItsNewGroupsPriorityAndEasing() {
        KeyedLightGroup<Object> low = owner.newKeyedGroup().shareKeys(true).priority(LightPriority.LOW);
        KeyedLightGroup<Object> high = owner.newKeyedGroup().shareKeys(true).priority(LightPriority.HIGH);
        KeyedLightGroup<Object> unsmooth = owner.newKeyedGroup().shareKeys(true).smooth(false);
        owner.newGroup().set(List.of(PointLight.at(1, 0, 0).reach(16)));
        Light red = PointLight.at(4, 0, 0).color(0xFF0000);
        low.set(Map.of(KEY, red));
        settle(1);
        PlacedLight passed = lightsOf(low).get(KEY);
        assertFalse(passed.drawn, "ranked under the other light at a cap of one");
        low.set(Map.of());
        high.set(Map.of(KEY, red.color(0x0000FF)));
        assertSame(passed, lightsOf(high).get(KEY));
        registry.tick(true);
        TestEngine.frame(registry, 1, 0.5F);
        assertEquals(0x800080, passed.color(), "eased half way to its new color, its new group smooth");
        settle(1);
        assertEquals(List.of(passed), TestEngine.frame(registry, 1, 0F), "ranked first, its new group high");
        high.set(Map.of());
        unsmooth.set(Map.of(KEY, red.color(0x00FF00)));
        assertSame(passed, lightsOf(unsmooth).get(KEY));
        TestEngine.frame(registry, 1, 0.5F);
        assertEquals(0x00FF00, passed.color(), "drawn as set at once, its new group not smooth");
    }

    @Test
    void aKeyTurnedNotSmoothKeepsItsLightAndIsDrawnAsSet() {
        KeyedLightGroup<Object> sign = owner.newKeyedGroup();
        Light failing = PointLight.at(4, 0, 0).color(0xFF0000);
        Light steady = PointLight.at(5, 0, 0).color(0xFF0000);
        sign.set(Map.of(KEY, failing, new Piece(5, 0, 0), steady));
        settle();
        PlacedLight placed = lightsOf(sign).get(KEY);
        sign.set(Map.of(KEY, failing.color(0x0000FF).smooth(false), new Piece(5, 0, 0), steady));
        TestEngine.frame(registry, ROOMY, 0.5F);
        assertSame(placed, lightsOf(sign).get(KEY), "the same light");
        assertEquals(1F, placed.fade(), "never faded");
        assertEquals(0x0000FF, placed.color(), "drawn as set from the next frame");
        sign.set(Map.of(KEY, failing.color(0x00FF00), new Piece(5, 0, 0), steady));
        TestEngine.frame(registry, ROOMY, 0.5F);
        assertEquals(0x0000FF, placed.color(), "smooth again, it waits for the tick's keyframe");
        registry.tick(true);
        TestEngine.frame(registry, ROOMY, 0.5F);
        assertEquals(0x008080, placed.color(), "then eases half way to its new color");
        assertSame(placed, lightsOf(sign).get(KEY));
    }

    @Test
    void aKeyGivenAgainCountingAsMoreKeepsItsLightAndEasesTheCount() {
        KeyedLightGroup<Object> sign = owner.newKeyedGroup();
        Light tube = PointLight.at(4, 0, 0).color(0xFF0000);
        sign.set(Map.of(KEY, tube));
        settle();
        PlacedLight placed = lightsOf(sign).get(KEY);
        sign.set(Map.of(KEY, tube.countsAs(8F)));
        assertSame(placed, lightsOf(sign).get(KEY), "the count no part of its key");
        registry.tick(true);
        TestEngine.frame(registry, ROOMY, 0.5F);
        assertEquals(1F, placed.fade(), "never faded");
        assertEquals(4.5F, placed.countsAs(), 1e-5F, "eased half way to its new count");
        assertEquals(4.5F, placed.intensity(), 1e-5F, "and its intensity with it");
    }

    @Test
    void aLightPassedBetweenGroupsFollowingPosesIsPlacedByTheNewPose() {
        KeyedLightGroup<Object> first = owner.newKeyedGroup().shareKeys(true).follow(KeyedLightsTest::twoEast);
        KeyedLightGroup<Object> second = owner.newKeyedGroup().shareKeys(true).follow(KeyedLightsTest::fourEast);
        Light lamp = PointLight.at(1, 0, 0);
        first.set(Map.of(KEY, lamp));
        settle();
        PlacedLight passed = lightsOf(first).get(KEY);
        assertEquals(3, passed.x1());
        first.set(Map.of());
        second.set(Map.of(KEY, lamp));
        assertTrue(second.continued(KEY), "a key of the mod's own may name the thing it lies on");
        TestEngine.tickAndFrame(registry, ROOMY);
        assertEquals(5, passed.x1(), "placed by the pose of the group holding it");
    }

    @Test
    void aLightKeptByPlacePassesBetweenGroupsFollowingPosesOnlyUnderTheSamePose() {
        PoseSource twoEast = KeyedLightsTest::twoEast;
        KeyedLightGroup<Object> first = owner.newKeyedGroup().shareKeys(true).follow(twoEast);
        KeyedLightGroup<Object> same = owner.newKeyedGroup().shareKeys(true).follow(twoEast);
        KeyedLightGroup<Object> other = owner.newKeyedGroup().shareKeys(true).follow(KeyedLightsTest::fourEast);
        Light lamp = PointLight.at(1, 0, 0);
        first.set(LightKey.byPlace(List.of(lamp)));
        settle();
        PlacedLight passed = registry.recordOf(first).lights.get(0);
        first.set(LightKey.byPlace(List.of()));
        assertEquals(0F, other.visibility(LightKey.at(lamp)), "not another pose's to continue");
        other.set(LightKey.byPlace(List.of(lamp)));
        assertFalse(other.continued(LightKey.at(lamp)), "another thing's place: its own light, never one jumping");
        assertNotSame(passed, registry.recordOf(other).lights.get(0));
        same.set(LightKey.byPlace(List.of(lamp)));
        assertTrue(same.continued(LightKey.at(lamp)), "the same pose object");
        assertSame(passed, registry.recordOf(same).lights.get(0));
    }

    @Test
    void groupsSharingNoKeysNeverPassLightsButEachContinuesItsOwn() {
        KeyedLightGroup<Object> from = owner.newKeyedGroup();
        KeyedLightGroup<Object> to = owner.newKeyedGroup();
        KeyedLightGroup<Object> sharing = owner.newKeyedGroup().shareKeys(true);
        from.set(Map.of(KEY, STRIP));
        settle();
        PlacedLight own = lightsOf(from).get(KEY);
        from.set(Map.of());
        to.set(Map.of(KEY, STRIP));
        sharing.set(Map.of(KEY, STRIP));
        assertFalse(to.continued(KEY) || sharing.continued(KEY));
        assertNotSame(own, lightsOf(to).get(KEY));
        assertNotSame(own, lightsOf(sharing).get(KEY));
        from.set(Map.of(KEY, STRIP));
        assertTrue(from.continued(KEY), "its own light, from its own keys");
        assertSame(own, lightsOf(from).get(KEY));
    }

    @Test
    void aKeyLetGoTwiceBeforeItIsTakenGivesTheLaterLight() {
        KeyedLightGroup<Object> first = owner.newKeyedGroup().shareKeys(true);
        KeyedLightGroup<Object> second = owner.newKeyedGroup().shareKeys(true);
        KeyedLightGroup<Object> to = owner.newKeyedGroup().shareKeys(true);
        first.set(Map.of(KEY, STRIP));
        second.set(Map.of(KEY, STRIP));
        PlacedLight later = lightsOf(second).get(KEY);
        first.set(Map.of());
        second.set(Map.of());
        to.set(Map.of(KEY, STRIP));
        assertSame(later, lightsOf(to).get(KEY));
    }

    @Test
    void lightsPassOnlyBetweenGroupsAlikeInShadowsAndPose() {
        KeyedLightGroup<Object> from = owner.newKeyedGroup().shareKeys(true);
        KeyedLightGroup<Object> shadowless = owner.newKeyedGroup().shareKeys(true).shadows(false);
        KeyedLightGroup<Object> posed = owner.newKeyedGroup().shareKeys(true)
            .follow((partialTick, localToWorld) -> true);
        from.set(Map.of(KEY, STRIP));
        settle();
        from.set(Map.of());
        shadowless.set(Map.of(KEY, STRIP));
        posed.set(Map.of(KEY, STRIP));
        assertFalse(shadowless.continued(KEY) || posed.continued(KEY));
        KeyedLightGroup<Object> alike = owner.newKeyedGroup().shareKeys(true);
        alike.set(Map.of(KEY, STRIP));
        assertTrue(alike.continued(KEY), "still waiting for a group alike");
    }

    @Test
    void aLeaseRunningOutLetsItsLightsWaitForAnotherGroup() {
        KeyedLightGroup<Object> leased = owner.newKeyedGroup().shareKeys(true).lease(6);
        KeyedLightGroup<Object> to = owner.newKeyedGroup().shareKeys(true);
        leased.set(Map.of(KEY, STRIP));
        settle();
        PlacedLight passed = lightsOf(leased).get(KEY);
        TestEngine.tickAndFrame(registry, ROOMY);
        TestEngine.tickAndFrame(registry, ROOMY);
        assertTrue(lightsOf(leased).isEmpty(), "run out");
        to.set(Map.of(KEY, STRIP));
        assertSame(passed, lightsOf(to).get(KEY));
    }

    @Test
    void leavingTheLevelLeavesNoLightWaiting() {
        KeyedLightGroup<Object> from = owner.newKeyedGroup().shareKeys(true);
        KeyedLightGroup<Object> to = owner.newKeyedGroup().shareKeys(true);
        from.set(Map.of(KEY, STRIP));
        settle();
        PlacedLight left = lightsOf(from).get(KEY);
        from.set(Map.of());
        registry.leaveLevel();
        assertTrue(registry.standInBlocks().isEmpty(), "its blocks let go with it");
        to.set(Map.of(KEY, STRIP));
        assertFalse(to.continued(KEY));
        assertNotSame(left, lightsOf(to).get(KEY));
    }

    /** The group's lights by key, as the registry keeps them. */
    private Map<Object, PlacedLight> lightsOf(KeyedLightGroup<Object> group) {
        return registry.recordOf(group).byKey;
    }

    /** A few client ticks, each followed by a frame, so that fades finish. */
    private void settle() {
        settle(ROOMY);
    }

    /** A few client ticks, each followed by a frame for a backend taking that many lights. */
    private void settle(int maxLights) {
        for (int tick = 0; tick < 4; tick++) {
            TestEngine.tickAndFrame(registry, maxLights);
        }
    }

    /** The strip moved that many blocks east, onto other blocks. */
    private static Light shifted(int east) {
        return SegmentLight.between(4 + east, 64.5, 0.5, 9 + east, 64.5, 0.5).color(0xFF3030).reach(12)
            .standsIn(true);
    }

    /** A pose two blocks east of the world's origin. */
    private static boolean twoEast(float partialTick, Matrix4d localToWorld) {
        localToWorld.translation(2, 0, 0);
        return true;
    }

    /** A pose four blocks east of the world's origin. */
    private static boolean fourEast(float partialTick, Matrix4d localToWorld) {
        localToWorld.translation(4, 0, 0);
        return true;
    }
}

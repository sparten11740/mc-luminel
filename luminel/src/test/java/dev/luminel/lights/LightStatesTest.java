package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.KeyedLightGroup;
import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightKey;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightState;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.SpotLight;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * How a group's light fared in the last frame, by index, by key (an Integer among them) or by handle: new until a
 * frame has chosen it, drawn, held back for its shadow, waiting for a place, past the cap, not drawable (a reach of 0
 * among them), in another level once the group's is left, waiting under its key once let go and none once that faded,
 * for a key never given or an index without a light; each the reason the debugging commands give, coarser.
 */
class LightStatesTest {
    private static final int ROOMY = 64;
    private static final Light NEAR = PointLight.at(1, 0, 0).reach(8);
    private static final Light FAR = PointLight.at(20, 0, 0).reach(4);

    private final LightRegistry registry = TestEngine.freshRegistry();
    private final LightOwner owner = LuminelApi.owner("why-mod");

    @Test
    void aLightIsNewUntilAFrameChoosesItThenDrawn() {
        KeyedLightGroup<Object> group = owner.newKeyedGroup();
        group.set(LightKey.byPlace(List.of(NEAR)));
        assertEquals(LightState.NEW, group.state(LightKey.at(NEAR)));
        TestEngine.tickAndFrame(registry, ROOMY);
        assertEquals(LightState.DRAWN, group.state(LightKey.at(NEAR)), "fading in");
        settle(ROOMY);
        assertEquals(LightState.DRAWN, group.state(LightKey.at(NEAR)), "whole");
        assertEquals(LightState.NONE, group.state("never given"));
    }

    @Test
    void aHandleSaysHowItsLightFaredAndWhetherItWasInSight() {
        LightHandle lamp = owner.newHandleGroup().add(NEAR);
        assertEquals(LightState.NEW, lamp.state());
        assertFalse(lamp.inSight());
        TestEngine.tickAndFrame(registry, ROOMY);
        assertEquals(LightState.DRAWN, lamp.state());
        assertTrue(lamp.inSight());
        lamp.remove();
        assertEquals(LightState.NONE, lamp.state());
        assertFalse(lamp.inSight());
    }

    @Test
    void aGroupKeyedByIntegersAnswersByKey() {
        KeyedLightGroup<Integer> tubes = owner.newKeyedGroup();
        tubes.set(Map.of(7, NEAR, 9, FAR));
        settle(1);
        assertEquals(LightState.DRAWN, tubes.state(7), "a boxed int is a key");
        assertEquals(LightState.PAST_CAP, tubes.state(9));
        tubes.set(Map.of(9, FAR));
        assertEquals(LightState.WAITING_UNDER_KEY, tubes.state(7));
    }

    @Test
    void aLightHeldBackForItsShadowWaitsForIt() {
        KeyedLightGroup<Object> group = owner.newKeyedGroup();
        group.set(LightKey.byPlace(List.of(NEAR)));
        TestEngine.tickAndFrame(registry, ROOMY);
        registry.noteShown(light -> false);
        assertEquals(LightState.WAITING_FOR_SHADOW, group.state(LightKey.at(NEAR)));
    }

    @Test
    void aLightRankedBelowTheCapIsPastIt() {
        KeyedLightGroup<Object> group = owner.newKeyedGroup();
        group.set(LightKey.byPlace(List.of(NEAR, FAR)));
        settle(1);
        assertEquals(LightState.DRAWN, group.state(LightKey.at(NEAR)));
        assertEquals(LightState.PAST_CAP, group.state(LightKey.at(FAR)));
    }

    @Test
    void aLightChosenOverOneStillDrawnWaitsForItsPlaceAsThatFadesOut() {
        LightGroup group = owner.newGroup();
        group.set(List.of(FAR));
        settle(1);
        group.set(List.of(FAR, NEAR.reach(16)));
        TestEngine.tickAndFrame(registry, 1);
        assertEquals(LightState.WAITING_FOR_PLACE, group.state(1), "chosen, its place still taken");
        assertEquals(LightState.PAST_CAP, group.state(0), "fading out");
        settle(1);
        assertEquals(LightState.DRAWN, group.state(1), "its place freed");
    }

    @Test
    void aLightOfNoReachIsNotDrawableAndLeavesTheDrawnAtOnce() {
        LightGroup group = owner.newGroup();
        group.set(List.of(NEAR.reach(0)));
        settle(ROOMY);
        assertEquals(LightState.NOT_DRAWABLE, group.state(0));
        assertEquals(List.of(), TestEngine.tickAndFrame(registry, ROOMY), "never handed to a backend");
        group.set(List.of(NEAR));
        settle(ROOMY);
        group.set(List.of(NEAR.reach(-2)));
        assertEquals(List.of(), TestEngine.tickAndFrame(registry, ROOMY), "gone at once, no fade out");
        assertEquals(0F, group.visibility(0));
        assertEquals(LightState.NOT_DRAWABLE, group.state(0));
        assertEquals(1, registry.count(), "still placed");
    }

    @Test
    void aLightOfAKindTheBackendDrawsNotIsNotDrawable() {
        KeyedLightGroup<Object> group = owner.newKeyedGroup();
        Light spot = SpotLight.at(1, 2, 0);
        group.set(LightKey.byPlace(List.of(spot)));
        registry.tick(true);
        TestEngine.frame(registry, ROOMY, TestEngine.STRETCHES);
        assertEquals(LightState.NOT_DRAWABLE, group.state(LightKey.at(spot)));
    }

    @Test
    void aLightLetGoWaitsUnderItsKeyForAGroupSharingKeysThenIsNone() {
        KeyedLightGroup<Object> from = owner.newKeyedGroup().shareKeys(true);
        KeyedLightGroup<Object> to = owner.newKeyedGroup().shareKeys(true);
        KeyedLightGroup<Object> apart = owner.newKeyedGroup();
        from.set(LightKey.byPlace(List.of(NEAR)));
        settle(ROOMY);
        from.set(LightKey.byPlace(List.of()));
        assertEquals(LightState.WAITING_UNDER_KEY, to.state(LightKey.at(NEAR)));
        assertEquals(LightState.WAITING_UNDER_KEY, from.state(LightKey.at(NEAR)));
        assertEquals(LightState.NONE, apart.state(LightKey.at(NEAR)), "not its to continue");
        settle(ROOMY);
        assertEquals(LightState.NONE, to.state(LightKey.at(NEAR)), "faded out, waiting no longer");
    }

    @Test
    void aLightTakenAfterAFrameItWaitedThroughSaysItWaitedThenIsDrawn() {
        KeyedLightGroup<Object> from = owner.newKeyedGroup().shareKeys(true);
        KeyedLightGroup<Object> to = owner.newKeyedGroup().shareKeys(true);
        from.set(LightKey.byPlace(List.of(NEAR)));
        settle(ROOMY);
        from.set(LightKey.byPlace(List.of()));
        TestEngine.tickAndFrame(registry, ROOMY);
        to.set(LightKey.byPlace(List.of(NEAR)));
        assertEquals(LightState.WAITING_UNDER_KEY, to.state(LightKey.at(NEAR)), "as it was in the last frame");
        TestEngine.tickAndFrame(registry, ROOMY);
        assertEquals(LightState.DRAWN, to.state(LightKey.at(NEAR)), "continued, fading back in");
    }

    @Test
    void aLightTakenBeforeAnyFrameItWaitedThroughIsDrawn() {
        KeyedLightGroup<Object> from = owner.newKeyedGroup().shareKeys(true);
        KeyedLightGroup<Object> to = owner.newKeyedGroup().shareKeys(true);
        from.set(LightKey.byPlace(List.of(NEAR)));
        settle(ROOMY);
        from.set(LightKey.byPlace(List.of()));
        to.set(LightKey.byPlace(List.of(NEAR)));
        assertEquals(LightState.DRAWN, to.state(LightKey.at(NEAR)), "drawn whole in the last frame");
    }

    @Test
    void aLightByIndexIsNoneWhereTheGroupHasNoneNewUntilAFrameChoosesItThenDrawn() {
        LightGroup group = owner.newGroup();
        assertEquals(LightState.NONE, group.state(0), "no light yet");
        group.set(List.of(NEAR));
        assertEquals(LightState.NEW, group.state(0));
        TestEngine.tickAndFrame(registry, ROOMY);
        assertEquals(LightState.DRAWN, group.state(0), "fading in");
        assertEquals(LightState.NONE, group.state(1), "past the list's end");
        assertEquals(LightState.NONE, group.state(-1));
    }

    @Test
    void aLightByIndexRankedBelowTheCapIsPastIt() {
        LightGroup group = owner.newGroup();
        group.set(List.of(NEAR, FAR));
        settle(1);
        assertEquals(LightState.DRAWN, group.state(0));
        assertEquals(LightState.PAST_CAP, group.state(1));
    }

    @Test
    void aLightByIndexOfAGroupWhoseLevelWasLeftIsInAnotherLevel() {
        Object level = new Object();
        TestEngine.enterLevel(level);
        LightGroup group = owner.newGroup(level);
        group.set(List.of(NEAR));
        settle(ROOMY);
        assertEquals(LightState.DRAWN, group.state(0));
        TestEngine.enterLevel(new Object());
        registry.leaveLevel();
        assertEquals(LightState.OTHER_LEVEL, group.state(0));
    }

    /** A few client ticks, each followed by a frame for a backend taking that many lights. */
    private void settle(int maxLights) {
        for (int tick = 0; tick < 4; tick++) {
            TestEngine.tickAndFrame(registry, maxLights);
        }
    }
}

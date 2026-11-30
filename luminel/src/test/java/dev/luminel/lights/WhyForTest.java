package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightKey;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightState;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.SpotLight;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * How a group's light fared in the last frame, by key: new until a frame has chosen it, drawn, held back for its
 * shadow, past the cap, not drawable, waiting under its key once let go and none once that faded or for a key never
 * given; each the reason the debugging commands give, coarser.
 */
class WhyForTest {
    private static final int ROOMY = 64;
    private static final Light NEAR = PointLight.at(1, 0, 0).reach(8);
    private static final Light FAR = PointLight.at(20, 0, 0).reach(4);

    private final LightRegistry registry = TestEngine.freshRegistry();
    private final LightOwner owner = LuminelApi.owner("why-mod");

    @Test
    void aLightIsNewUntilAFrameChoosesItThenDrawn() {
        LightGroup group = owner.group();
        group.setByPlace(List.of(NEAR));
        assertEquals(LightState.NEW, group.whyFor(LightKey.at(NEAR)));
        TestEngine.tickAndFrame(registry, ROOMY);
        assertEquals(LightState.DRAWN, group.whyFor(LightKey.at(NEAR)), "fading in");
        settle(ROOMY);
        assertEquals(LightState.DRAWN, group.whyFor(LightKey.at(NEAR)), "whole");
        assertEquals(LightState.NONE, group.whyFor("never given"));
    }

    @Test
    void aLightHeldBackForItsShadowWaitsForIt() {
        LightGroup group = owner.group();
        group.setByPlace(List.of(NEAR));
        TestEngine.tickAndFrame(registry, ROOMY);
        registry.noteShown(light -> false);
        assertEquals(LightState.WAITING_FOR_SHADOW, group.whyFor(LightKey.at(NEAR)));
    }

    @Test
    void aLightRankedBelowTheCapIsPastIt() {
        LightGroup group = owner.group();
        group.setByPlace(List.of(NEAR, FAR));
        settle(1);
        assertEquals(LightState.DRAWN, group.whyFor(LightKey.at(NEAR)));
        assertEquals(LightState.PAST_CAP, group.whyFor(LightKey.at(FAR)));
    }

    @Test
    void aLightOfAKindTheBackendDrawsNotIsNotDrawable() {
        LightGroup group = owner.group();
        Light spot = SpotLight.at(1, 2, 0);
        group.setByPlace(List.of(spot));
        registry.tick();
        TestEngine.frame(registry, ROOMY, TestEngine.STRETCHES);
        assertEquals(LightState.NOT_DRAWABLE, group.whyFor(LightKey.at(spot)));
    }

    @Test
    void aLightLetGoWaitsUnderItsKeyForAGroupSharingKeysThenIsNone() {
        LightGroup from = owner.group().shareKeys(true);
        LightGroup to = owner.group().shareKeys(true);
        LightGroup apart = owner.group();
        from.setByPlace(List.of(NEAR));
        settle(ROOMY);
        from.setByPlace(List.of());
        assertEquals(LightState.WAITING_UNDER_KEY, to.whyFor(LightKey.at(NEAR)));
        assertEquals(LightState.WAITING_UNDER_KEY, from.whyFor(LightKey.at(NEAR)));
        assertEquals(LightState.NONE, apart.whyFor(LightKey.at(NEAR)), "not its to continue");
        settle(ROOMY);
        assertEquals(LightState.NONE, to.whyFor(LightKey.at(NEAR)), "faded out, waiting no longer");
    }

    @Test
    void aLightTakenAfterAFrameItWaitedThroughSaysItWaitedThenIsDrawn() {
        LightGroup from = owner.group().shareKeys(true);
        LightGroup to = owner.group().shareKeys(true);
        from.setByPlace(List.of(NEAR));
        settle(ROOMY);
        from.setByPlace(List.of());
        TestEngine.tickAndFrame(registry, ROOMY);
        to.setByPlace(List.of(NEAR));
        assertEquals(LightState.WAITING_UNDER_KEY, to.whyFor(LightKey.at(NEAR)), "as it was in the last frame");
        TestEngine.tickAndFrame(registry, ROOMY);
        assertEquals(LightState.DRAWN, to.whyFor(LightKey.at(NEAR)), "continued, fading back in");
    }

    @Test
    void aLightTakenBeforeAnyFrameItWaitedThroughIsDrawn() {
        LightGroup from = owner.group().shareKeys(true);
        LightGroup to = owner.group().shareKeys(true);
        from.setByPlace(List.of(NEAR));
        settle(ROOMY);
        from.setByPlace(List.of());
        to.setByPlace(List.of(NEAR));
        assertEquals(LightState.DRAWN, to.whyFor(LightKey.at(NEAR)), "drawn whole in the last frame");
    }

    /** A few client ticks, each followed by a frame for a backend taking that many lights. */
    private void settle(int maxLights) {
        for (int tick = 0; tick < 4; tick++) {
            TestEngine.tickAndFrame(registry, maxLights);
        }
    }
}

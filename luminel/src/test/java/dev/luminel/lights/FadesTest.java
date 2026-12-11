package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.LightHandle;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Lights coming and going without popping: a light fades in and out over three ticks, and at the cap a better light
 * waits while the one it displaces fades out, so the backend never draws more than it takes and no fade jumps; a light
 * placed just as one taken away takes over its place and fade.
 */
class FadesTest {
    /** How close two fades must be to count as the same. */
    private static final float CLOSE = 1e-5F;

    private LightRegistry registry;
    private LightOwner owner;

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        owner = LuminelApi.owner("mymod");
    }

    @Test
    void aNewLightFadesInOverThreeTicks() {
        owner.newHandleGroup().add(PointLight.at(1, 0, 0));
        assertEquals(0F, TestEngine.frame(registry, 8, 0F).get(0).fade(), CLOSE);
        assertEquals(1F / 6, TestEngine.frame(registry, 8, 0.5F).get(0).fade(), CLOSE);
        assertEquals(1F / 3, TestEngine.tickAndFrame(registry, 8).get(0).fade(), CLOSE);
        assertEquals(2F / 3, TestEngine.tickAndFrame(registry, 8).get(0).fade(), CLOSE);
        assertEquals(1F, TestEngine.tickAndFrame(registry, 8).get(0).fade(), CLOSE);
    }

    @Test
    void aRemovedLightFadesOutWhereItWasThenGoes() {
        LightHandle lamp = owner.newHandleGroup().add(PointLight.at(1, 0, 0));
        for (int tick = 0; tick < 4; tick++) {
            TestEngine.tickAndFrame(registry, 8);
        }
        lamp.remove();
        DrawnLight fading = TestEngine.tickAndFrame(registry, 8).get(0);
        assertEquals(2F / 3, fading.fade(), CLOSE);
        assertEquals(1, fading.x1());
        assertEquals(1F / 3, TestEngine.tickAndFrame(registry, 8).get(0).fade(), CLOSE);
        assertEquals(List.of(), TestEngine.tickAndFrame(registry, 8));
    }

    @Test
    void aLightPlacedJustAsOneTakenAwayTakesOverItsPlaceAndFade() {
        LightHandle lamp = owner.newHandleGroup().add(PointLight.at(1, 0, 0).reach(8).standsIn(true));
        TestEngine.tickAndFrame(registry, 8);
        DrawnLight before = TestEngine.tickAndFrame(registry, 8).get(0);
        int blocks = registry.standInVersion();
        lamp.remove();
        LightHandle again = owner.newHandleGroup().add(PointLight.at(1, 0, 0).reach(8).standsIn(true).color(0xFF0000));
        List<? extends DrawnLight> drawn = TestEngine.frame(registry, 8, 0.5F);
        assertEquals(1, drawn.size(), "drawn as one");
        assertTrue(before.fade() < 1F, "the first fading in still");
        assertEquals(before.fade() + 1F / 6, drawn.get(0).fade(), CLOSE, "fading in on from where the first was");
        assertSame(before, drawn.get(0).tookOver());
        assertEquals(0xFFFFFF, drawn.get(0).color(), "in the first's color until the tick eases it to its own");
        assertEquals(drawn.get(0).fade(), again.visibility(), CLOSE, "shown as far as the first was");
        assertNull(TestEngine.tickAndFrame(registry, 8).get(0).tookOver(), "for that frame alone");
        assertEquals(blocks, registry.standInVersion(), "the same block stood in for throughout");
    }

    @Test
    void aLightPlacedElsewhereOrAsAnotherKindFadesInAsTheOneTakenAwayFadesOut() {
        LightHandle lamp = owner.newHandleGroup().add(PointLight.at(1, 0, 0).reach(8));
        for (int tick = 0; tick < 4; tick++) {
            TestEngine.tickAndFrame(registry, 8);
        }
        lamp.remove();
        owner.newHandleGroup().add(PointLight.at(1, 0, 0).reach(6));
        owner.newHandleGroup().add(PointLight.at(1.01, 0, 0).reach(8));
        owner.newHandleGroup().add(PointLight.at(1, 0, 0).reach(8).facing(0, 1, 0));
        List<Float> fades = TestEngine.tickAndFrame(registry, 8).stream().map(DrawnLight::fade).sorted().toList();
        assertEquals(4, fades.size());
        for (int at = 0; at < fades.size(); at++) {
            assertEquals(at < 3 ? 1F / 3 : 2F / 3, fades.get(at), CLOSE, "the others fading in, the first out");
        }
    }

    @Test
    void atTheCapABetterLightWaitsForAPlaceAndNoLightPops() {
        owner.newHandleGroup().add(PointLight.at(20, 0, 0).reach(8));
        Map<Double, Float> fades = new HashMap<>();
        for (int tick = 0; tick < 4; tick++) {
            fades = checkedFrame(fades, 1);
        }
        owner.newHandleGroup().add(PointLight.at(2, 0, 0).reach(8));
        for (int tick = 0; tick < 3; tick++) {
            fades = checkedFrame(fades, 1);
        }
        assertEquals(Map.of(2.0, 1F / 3), fades);
        for (int tick = 0; tick < 3; tick++) {
            fades = checkedFrame(fades, 1);
        }
        assertEquals(Map.of(2.0, 1F), fades);
    }

    @Test
    void neverMoreLightsAreDrawnThanTheBackendTakes() {
        Map<Double, Float> fades = new HashMap<>();
        for (int light = 0; light < 12; light++) {
            owner.newHandleGroup().add(PointLight.at(30 - light * 2, 0, 0).reach(8));
            fades = checkedFrame(fades, 4);
        }
        for (int tick = 0; tick < 12; tick++) {
            fades = checkedFrame(fades, 4);
        }
        assertEquals(4, fades.size());
        fades.values().forEach(fade -> assertEquals(1F, fade, CLOSE));
    }

    /**
     * Ticks and draws a frame for a backend taking {@code maxLights}, checks that it draws no more and that no light's
     * fade moved by more than a tick's share since {@code before}, and gives each light's fade by its x.
     */
    private Map<Double, Float> checkedFrame(Map<Double, Float> before, int maxLights) {
        List<? extends DrawnLight> drawn = TestEngine.tickAndFrame(registry, maxLights);
        assertTrue(drawn.size() <= maxLights, "drew " + drawn.size());
        Map<Double, Float> after = new HashMap<>();
        drawn.forEach(light -> after.put(light.x1(), light.fade()));
        before.forEach((x, fade) -> assertTrue(Math.abs(after.getOrDefault(x, 0F) - fade) <= 1F / 3 + CLOSE));
        after.forEach((x, fade) -> assertTrue(Math.abs(before.getOrDefault(x, 0F) - fade) <= 1F / 3 + CLOSE));
        return after;
    }
}

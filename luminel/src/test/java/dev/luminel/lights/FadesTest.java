package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.LightHandle;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.backend.DrawnLight;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Lights coming and going without popping: a light fades in over three ticks and out over three where it was, and at
 * the cap a better light waits for a place to come free while the one it displaces fades out, so the backend never
 * draws more than it takes and no light's fade jumps by more than a tick's share.
 */
class FadesTest {
    /** How close two fades must be to count as the same. */
    private static final float CLOSE = 1e-5F;

    private LightRegistry registry;
    private LightOwner owner;

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        owner = LuminelApi.owner("signmod");
    }

    @Test
    void aNewLightFadesInOverThreeTicks() {
        owner.group().add(PointLight.at(1, 0, 0));
        assertEquals(0F, TestEngine.frame(registry, 8, 0F).get(0).fade(), CLOSE);
        assertEquals(1F / 6, TestEngine.frame(registry, 8, 0.5F).get(0).fade(), CLOSE);
        assertEquals(1F / 3, TestEngine.tickAndFrame(registry, 8).get(0).fade(), CLOSE);
        assertEquals(2F / 3, TestEngine.tickAndFrame(registry, 8).get(0).fade(), CLOSE);
        assertEquals(1F, TestEngine.tickAndFrame(registry, 8).get(0).fade(), CLOSE);
    }

    @Test
    void aRemovedLightFadesOutWhereItWasThenGoes() {
        LightHandle lamp = owner.group().add(PointLight.at(1, 0, 0));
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
    void atTheCapABetterLightWaitsForAPlaceAndNoLightPops() {
        owner.group().add(PointLight.at(20, 0, 0).reach(8));
        Map<Double, Float> fades = new HashMap<>();
        for (int tick = 0; tick < 4; tick++) {
            fades = checkedFrame(fades, 1);
        }
        owner.group().add(PointLight.at(2, 0, 0).reach(8));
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
            owner.group().add(PointLight.at(30 - light * 2, 0, 0).reach(8));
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

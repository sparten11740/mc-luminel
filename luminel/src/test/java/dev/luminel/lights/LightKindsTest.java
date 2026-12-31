package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.HandleLightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.SegmentLight;
import dev.luminel.api.SpotLight;
import java.util.List;
import org.joml.Matrix4d;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Each kind of light as backends are handed it: a point and a segment as their stretches, and a spot light as a point
 * facing its aim with its cone in radians, turned with its group's pose; a backend drawing no cones is never handed a
 * spot light, not even one drawn before it took over.
 */
class LightKindsTest {
    /** How close two numbers must be to count as the same. */
    private static final double CLOSE = 1e-6;

    private LightRegistry registry;
    private HandleLightGroup group;

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        group = LuminelApi.owner("mymod").newHandleGroup();
    }

    @Test
    void aSpotLightIsDrawnAsAPointFacingItsAimInItsCone() {
        group.add(SpotLight.at(1, 2, 3).aim(0, 0, -4).cone(15, 45).falloff(0.5F));
        DrawnLight drawn = TestEngine.frame(registry, 8, 0F).get(0);
        assertEquals(List.of(1.0, 2.0, 3.0), List.of(drawn.x1(), drawn.y1(), drawn.z1()));
        assertEquals(List.of(1.0, 2.0, 3.0), List.of(drawn.x2(), drawn.y2(), drawn.z2()), "a point's stretch");
        assertTrue(drawn.hasFacing());
        assertEquals(-1, drawn.facingZ(), CLOSE);
        assertTrue(drawn.hasCone());
        assertEquals(Math.toRadians(15), drawn.coneInner(), CLOSE);
        assertEquals(Math.toRadians(45), drawn.coneOuter(), CLOSE);
        assertEquals(0.5F, drawn.falloff());
    }

    @Test
    void pointsAndSegmentsShineAllRound() {
        group.add(PointLight.at(1, 0, 0).facing(0, 1, 0).falloff(0.5F));
        group.add(SegmentLight.between(2, 0, 0, 4, 0, 0));
        for (DrawnLight drawn : TestEngine.frame(registry, 8, 0F)) {
            assertEquals(drawn.hasFacing() ? 0.5F : 1F, drawn.falloff(), "a segment has none of its own");
            assertFalse(drawn.hasCone());
            assertEquals(DrawnLight.OPEN_CONE, drawn.coneInner());
            assertEquals(DrawnLight.OPEN_CONE, drawn.coneOuter());
        }
    }

    @Test
    void settingASpotLightToAPointTakesItsConeAway() {
        LightHandle lamp = group.add(SpotLight.at(1, 0, 0));
        lamp.set(PointLight.at(1, 0, 0));
        assertFalse(TestEngine.frame(registry, 8, 0F).get(0).hasCone());
    }

    @Test
    void aPoseTurnsASpotLightsAim() {
        group.follow(this::turnedAQuarter);
        group.add(SpotLight.at(4, 0, 0).aim(1, 0, 0).cone(10, 20));
        DrawnLight drawn = TestEngine.frame(registry, 8, 0F).get(0);
        assertEquals(-4, drawn.z1(), CLOSE);
        assertEquals(0, drawn.facingX(), CLOSE);
        assertEquals(-1, drawn.facingZ(), CLOSE);
        assertEquals(Math.toRadians(20), drawn.coneOuter(), CLOSE, "the cone keeps its angles");
    }

    @Test
    void aBackendDrawingNoConesIsHandedNoSpotLight() {
        group.add(PointLight.at(1, 0, 0));
        group.add(SegmentLight.between(2, 0, 0, 4, 0, 0));
        group.add(SpotLight.at(5, 0, 0));
        List<? extends DrawnLight> stretches = TestEngine.frame(registry, 8, TestEngine.STRETCHES);
        assertEquals(2, stretches.size());
        assertTrue(stretches.stream().noneMatch(DrawnLight::hasCone));
        assertEquals(3, TestEngine.frame(registry, 8, LightKind.all()).size(), "a backend drawing cones takes it");
    }

    @Test
    void aSpotLightDrawnIsDroppedAtOnceForABackendDrawingNoCones() {
        group.add(PointLight.at(1, 0, 0));
        group.add(SpotLight.at(5, 0, 0));
        for (int tick = 0; tick < Selection.FADE_TICKS; tick++) {
            TestEngine.tickAndFrame(registry, 8);
        }
        List<? extends DrawnLight> stretches = TestEngine.frame(registry, 8, TestEngine.STRETCHES);
        assertEquals(1, stretches.size(), "the spot light not faded out as a point shining all round");
        assertFalse(stretches.get(0).hasCone());
    }

    /** A pose turning the group a quarter about the vertical, so that +x goes to -z. */
    private boolean turnedAQuarter(float partialTick, Matrix4d localToWorld) {
        localToWorld.rotateY(Math.PI / 2);
        return true;
    }
}

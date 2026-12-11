package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.Light;
import dev.luminel.api.PointLight;
import dev.luminel.render.MovingLights;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The lights of things that move, as placed: each thing offered is lit where its pose puts it, moved by its offset,
 * follows the pose from frame to frame, changes its light when offered another, and loses it once it is offered no
 * more; past the most lit the nearest keep theirs, and only the nearest cast shadows.
 */
class MovingLightsTest {
    private static final Light TORCH = PointLight.at(0, 0, 0).color(0xFFB866).reach(14);
    private static final Light SOUL = PointLight.at(0, 0, 0).color(0x57D9F2).reach(10);
    private static final int MAX = 256;

    private LightRegistry registry;
    private MovingLights<String> lights;
    /** Where each thing is, which its pose reads each frame. */
    private final Map<String, double[]> places = new HashMap<>();

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        lights = new MovingLights<>((thing, offset) -> (partialTick, pose) -> {
            double[] at = places.get(thing);
            if (at != null) {
                pose.translation(at[0] + offset[0], at[1] + offset[1], at[2] + offset[2]);
            }
            return at != null;
        });
    }

    @Test
    void aThingOfferedIsLitWhereItsPosePutsItMovedByItsOffsetAndFollowsIt() {
        places.put("player", new double[] {3, 64, 5});
        scan(Map.of("player", TORCH));
        DrawnLight drawn = frame().get(0);
        assertEquals(3.0, drawn.x1());
        assertEquals(65.0, drawn.y1());
        assertEquals(0xFFB866, drawn.color());
        places.put("player", new double[] {3.25, 64, 5});
        assertEquals(3.25, frame().get(0).x1());
        assertEquals(1, lights.placed());
    }

    @Test
    void aThingOfferedAnotherLightChangesItsLightAndOneOfferedNoMoreLosesIt() {
        places.put("player", new double[] {3, 64, 5});
        places.put("blaze", new double[] {8, 64, 5});
        scan(Map.of("player", TORCH, "blaze", TORCH));
        assertEquals(2, registry.count());
        scan(Map.of("player", SOUL));
        assertEquals(1, lights.placed());
        assertEquals(1, registry.count());
        registry.tick(true);
        registry.tick(true);
        assertTrue(frame().stream().anyMatch(light -> light.color() == 0x57D9F2 && light.reach() == 10F));
        lights.clear();
        assertEquals(0, registry.count());
    }

    @Test
    void pastTheMostLitTheNearestKeepTheirLights() {
        lights.begin();
        for (int thing = 0; thing < MovingLights.MOST_LIT + 40; thing++) {
            places.put("far" + thing, new double[] {40, 0, thing});
            lights.offer("far" + thing, TORCH, 0, 1, 0, 1600 + thing);
        }
        places.put("near", new double[] {2, 0, 0});
        lights.offer("near", SOUL, 0, 1, 0, 4);
        lights.place();
        assertEquals(MovingLights.MOST_LIT + 41, lights.found());
        assertEquals(MovingLights.MOST_LIT, lights.placed());
        assertTrue(frame().stream().anyMatch(light -> light.color() == 0x57D9F2));
    }

    @Test
    void onlyTheNearestCastShadows() {
        lights.begin();
        for (int thing = 0; thing <= MovingLights.MOST_SHADOWED; thing++) {
            places.put("mob" + thing, new double[] {thing * 4, 0, 0});
            lights.offer("mob" + thing, TORCH, 0, 1, 0, thing * 16);
        }
        lights.place();
        List<? extends DrawnLight> drawn = frame();
        assertEquals(MovingLights.MOST_SHADOWED, drawn.stream().filter(DrawnLight::shadows).count());
        assertFalse(drawn.stream().filter(light -> light.x1() == MovingLights.MOST_SHADOWED * 4).findFirst()
            .orElseThrow().shadows());
    }

    @Test
    void aThingGainingShadowsIsPlacedAnewSoThatItsOldLightFadesOutAsTheNewFadesIn() {
        places.put("far", new double[] {30, 0, 0});
        lights.begin();
        for (int thing = 0; thing < MovingLights.MOST_SHADOWED; thing++) {
            places.put("near" + thing, new double[] {thing, 0, 0});
            lights.offer("near" + thing, TORCH, 0, 1, 0, thing);
        }
        lights.offer("far", SOUL, 0, 1, 0, 900);
        lights.place();
        frame();
        TestEngine.tickAndFrame(registry, MAX);
        TestEngine.tickAndFrame(registry, MAX);
        TestEngine.tickAndFrame(registry, MAX);
        scan(Map.of("far", SOUL));
        assertEquals(1, lights.placed());
        List<? extends DrawnLight> crossing = TestEngine.tickAndFrame(registry, MAX).stream()
            .filter(light -> light.color() == 0x57D9F2).toList();
        assertEquals(2, crossing.size());
        assertEquals(1, crossing.stream().filter(DrawnLight::shadows).count());
    }

    private void scan(Map<String, Light> lit) {
        lights.begin();
        lit.forEach((thing, light) -> lights.offer(thing, light, 0, 1, 0, 16));
        lights.place();
    }

    private List<? extends DrawnLight> frame() {
        return TestEngine.frame(registry, MAX, 0F);
    }
}

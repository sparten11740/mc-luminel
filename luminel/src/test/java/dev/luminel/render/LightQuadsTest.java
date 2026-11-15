package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * Which lights share a quad: the lights round the camera share one over the whole screen, drawn first; lights
 * crowding the same part of the screen share one holding them all, set up as far off as the farthest reaches; lights
 * far apart keep quads of their own; and no quad takes more than its most.
 */
class LightQuadsTest {
    /** How closely a slope or depth must match. */
    private static final float CLOSE = 1e-5F;

    private final LightQuads quads = new LightQuads();

    @Test
    void theLightsRoundTheCameraShareOneQuadOverTheWholeScreenFirst() {
        add(new Vector3f(0, 0, -30), 4);
        add(new Vector3f(1, 0, -1), 8);
        add(new Vector3f(-2, 1, 0), 8);
        assertEquals(2, quads.count());
        assertTrue(quads.wholeScreen(0));
        assertEquals(List.of(1, 2), quads.lights(0));
        assertFalse(quads.wholeScreen(1));
        assertEquals(List.of(0), quads.lights(1));
    }

    @Test
    void lightsCrowdingTogetherShareAQuadHoldingThemAll() {
        LightVolume near = add(new Vector3f(0, 0, -30), 6);
        LightVolume beside = add(new Vector3f(2, 1, -34), 6);
        assertEquals(1, quads.count());
        assertEquals(List.of(0, 1), quads.lights(0));
        assertEquals(Math.min(near.leastX(), beside.leastX()), quads.leastX(0), CLOSE);
        assertEquals(Math.min(near.leastY(), beside.leastY()), quads.leastY(0), CLOSE);
        assertEquals(Math.max(near.mostX(), beside.mostX()), quads.mostX(0), CLOSE);
        assertEquals(Math.max(near.mostY(), beside.mostY()), quads.mostY(0), CLOSE);
        assertEquals(beside.depth(), quads.depth(0), CLOSE, "the quad stands beyond the farther light's reach");
    }

    @Test
    void lightsFarApartKeepQuadsOfTheirOwn() {
        LightVolume left = add(new Vector3f(-20, 0, -30), 4);
        add(new Vector3f(20, 0, -30), 4);
        assertEquals(2, quads.count());
        assertEquals(left.leastX(), quads.leastX(0), CLOSE);
        assertEquals(left.mostX(), quads.mostX(0), CLOSE);
    }

    @Test
    void noQuadTakesMoreThanItsMost() {
        int lights = LightQuads.MOST_LIGHTS_A_QUAD + 4;
        for (int i = 0; i < lights; i++) {
            add(new Vector3f(0, 0, -30), 6);
        }
        assertEquals(2, quads.count());
        assertEquals(LightQuads.MOST_LIGHTS_A_QUAD, quads.lights(0).size());
        assertEquals(4, quads.lights(1).size());
    }

    /** Adds a point light at that view-space position with that reach, and gives its volume. */
    private LightVolume add(Vector3f at, float reach) {
        LightVolume volume = new LightVolume();
        volume.measure(at, at, reach);
        quads.add(volume);
        return volume;
    }
}

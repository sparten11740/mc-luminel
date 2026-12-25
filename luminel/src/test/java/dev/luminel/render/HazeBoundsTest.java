package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** The rectangle a beam is drawn over: every place of its cone in it, and less than its ball's from beside a beam. */
class HazeBoundsTest {
    private final LightVolume ball = new LightVolume();
    private final HazeBounds bounds = new HazeBounds();
    private final Random random = new Random(11);

    private void measure(Vector3f tip, Vector3f aim, float reach, float outer) {
        ball.measureCone(tip, aim, reach, outer);
        bounds.measure(tip, aim, reach, outer, ball);
    }

    private float between(double least, double most) {
        return (float) (least + (most - least) * random.nextDouble());
    }

    @Test
    void everyPlaceOfTheConeLiesWithin() {
        int bounded = 0;
        for (int round = 0; round < 3000; round++) {
            Vector3f tip = new Vector3f(between(-30, 30), between(-20, 20), between(-50, 10));
            Vector3f aim = new Vector3f(between(-1, 1), between(-1, 1), between(-1, 1)).normalize();
            float reach = between(1, 32);
            float outer = (float) Math.toRadians(between(1, 90));
            if (!ball.measureCone(tip, aim, reach, outer)) {
                continue;
            }
            measure(tip, aim, reach, outer);
            bounded += bounds.whole ? 0 : 1;
            for (int at = 0; at < 60; at++) {
                assertHolds(placeWithin(tip, aim, reach, outer));
            }
        }
        assertTrue(bounded > 1000, bounded + " bounded");
    }

    /** A place of a cone, as often on its edge as within it. */
    private Vector3f placeWithin(Vector3f tip, Vector3f aim, float reach, float outer) {
        Vector3f across = new Vector3f(between(-1, 1), between(-1, 1), between(-1, 1)).cross(aim).normalize();
        double off = random.nextBoolean() ? outer : outer * random.nextDouble();
        double far = random.nextBoolean() ? reach : reach * random.nextDouble();
        return new Vector3f(tip).fma((float) (far * Math.cos(off)), aim).fma((float) (far * Math.sin(off)), across);
    }

    private void assertHolds(Vector3f place) {
        float depth = -place.z;
        if (depth < 0.01F) {
            return;
        }
        assertTrue(depth >= bounds.near && depth <= bounds.far, "depth " + depth);
        boolean within = place.x / depth >= bounds.leastX && place.x / depth <= bounds.mostX
            && place.y / depth >= bounds.leastY && place.y / depth <= bounds.mostY;
        assertTrue(bounds.whole || within, "place " + place);
    }

    @Test
    void aBeamSeenFromBesideTakesLessThanTheScreen() {
        measure(new Vector3f(-14, 0, -16), new Vector3f(1, 0, 0), 32, (float) Math.toRadians(20));
        assertTrue(ball.wholeScreen(), "its ball holds the camera");
        assertFalse(bounds.whole);
        measure(new Vector3f(0, 0, -16), new Vector3f(0, 0, 1), 32, (float) Math.toRadians(20));
        assertTrue(bounds.whole, "one aimed past the camera");
    }
}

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

    /** Measures a light and its beam; false for one left out, as it lies behind the eye. */
    private boolean measure(Vector3f tip, Vector3f aim, float reach, float outer, float lens) {
        boolean drawn = ball.measureCone(tip, aim, reach, outer, lens);
        bounds.measure(tip, aim, reach, outer, lens, ball);
        return drawn;
    }

    private float between(double least, double most) {
        return (float) (least + (most - least) * random.nextDouble());
    }

    @Test
    void everyPlaceOfTheConeLiesWithin() {
        int bounded = 0;
        for (int round = 0; round < 3000; round++) {
            // As often near the plane through the eye, past which a light is left out.
            float before = random.nextBoolean() ? between(-3, 3) : between(-50, 10);
            Vector3f tip = new Vector3f(between(-30, 30), between(-20, 20), before);
            Vector3f aim = new Vector3f(between(-1, 1), between(-1, 1), between(-1, 1)).normalize();
            // As often a short reach or a nearly closed cone, where a lens lies furthest off what the cone lights.
            float reach = random.nextBoolean() ? between(0.1, 3) : between(1, 32);
            float outer = (float) Math.toRadians(random.nextBoolean() ? between(0, 6) : between(1, 90));
            float lens = random.nextBoolean() ? 0 : between(0, 2);
            boolean drawn = measure(tip, aim, reach, outer, lens);
            bounded += drawn && !bounds.whole ? 1 : 0;
            for (int at = 0; at < 60; at++) {
                assertHolds(placeWithin(tip, aim, reach, outer, lens), drawn);
            }
        }
        assertTrue(bounded > 1000, bounded + " bounded");
    }

    /** A place of a beam, as often on its edge as within it and as often near its lens as anywhere. */
    private Vector3f placeWithin(Vector3f tip, Vector3f aim, float reach, float outer, float lens) {
        Vector3f across = new Vector3f(between(-1, 1), between(-1, 1), between(-1, 1)).cross(aim).normalize();
        double ahead = (random.nextBoolean() ? Math.min(reach, 1) : reach) * random.nextDouble();
        double edge = Math.hypot(ahead * Math.tan(outer), lens);
        double aside = random.nextBoolean() ? edge : edge * random.nextDouble();
        double within = Math.min(1, reach / Math.hypot(ahead, aside));
        return new Vector3f(tip).fma((float) (ahead * within), aim).fma((float) (aside * within), across);
    }

    private void assertHolds(Vector3f place, boolean drawn) {
        float depth = -place.z;
        if (depth < 0.01F) {
            return;
        }
        assertTrue(drawn, "left out with a place in view, " + place);
        assertTrue(depth >= bounds.near && depth <= bounds.far, "depth " + depth);
        boolean within = place.x / depth >= bounds.leastX && place.x / depth <= bounds.mostX
            && place.y / depth >= bounds.leastY && place.y / depth <= bounds.mostY;
        assertTrue(bounds.whole || within, "place " + place);
    }

    @Test
    void aBeamSeenFromBesideTakesLessThanTheScreen() {
        measure(new Vector3f(-14, 0, -16), new Vector3f(1, 0, 0), 32, (float) Math.toRadians(20), 0);
        assertTrue(ball.wholeScreen(), "its ball holds the camera");
        assertFalse(bounds.whole);
        measure(new Vector3f(0, 0, -16), new Vector3f(0, 0, 1), 32, (float) Math.toRadians(20), 0);
        assertTrue(bounds.whole, "one aimed past the camera");
    }
}

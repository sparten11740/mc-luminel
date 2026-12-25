package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * The part of the screen a light can reach, as the renderer's quads cover it, for lights in front of, beside, behind
 * and round the camera, segments, narrow and wide spot cones, and a bobbing eye. A rectangle holds a light when every
 * point within its reach, seen from the eye, crosses the rectangle's plane inside it.
 */
class LightVolumeTest {
    /** How far a point may cross outside the rectangle, as a slope, for rounding in floats. */
    private static final float SLOPE_TOLERANCE = 1e-4F;
    /** How many directions round each end the tests sample points of the light's reach in. */
    private static final int DIRECTIONS = 400;
    /** How nearly straight up or down an aim may be for "up" still to give a way across it, as a cosine. */
    private static final float NEARLY_UP = 0.9F;

    private final LightVolume volume = new LightVolume();

    @Test
    void aLightStraightAheadReachesASquareRoundTheMiddle() {
        Vector3f ahead = new Vector3f(0, 0, -20);
        assertTrue(volume.measure(ahead, ahead, 4));
        assertFalse(volume.wholeScreen());
        float radius = 4 + LightVolume.BOB_MARGIN;
        float tangent = radius / (float) Math.sqrt(20 * 20 - radius * radius);
        assertEquals(-tangent, volume.leastX(), SLOPE_TOLERANCE);
        assertEquals(tangent, volume.mostX(), SLOPE_TOLERANCE);
        assertEquals(-tangent, volume.leastY(), SLOPE_TOLERANCE);
        assertEquals(tangent, volume.mostY(), SLOPE_TOLERANCE);
        assertEquals(20 + radius, volume.depth(), SLOPE_TOLERANCE);
    }

    @Test
    void aLightBesideTheViewReachesOnlyItsOwnSideTightly() {
        Vector3f beside = new Vector3f(20, -3, -20);
        assertTrue(volume.measure(beside, beside, 4));
        assertFalse(volume.wholeScreen());
        assertTrue(volume.leastX() > 0, "a light off to the right reaches nothing left of the middle");
        assertHolds(volume, reachOf(beside, beside, 4), new Vector3f());
        List<Vector3f> edge = reachOf(beside, beside, 4 + LightVolume.BOB_MARGIN);
        float most = (float) edge.stream().mapToDouble(point -> point.x / -point.z).max().orElseThrow();
        float least = (float) edge.stream().mapToDouble(point -> point.x / -point.z).min().orElseThrow();
        assertEquals(most, volume.mostX(), 0.01F, "the rectangle reaches no farther than the light");
        assertEquals(least, volume.leastX(), 0.01F, "the rectangle reaches no farther than the light");
    }

    @Test
    void aLightBehindTheCameraIsNotDrawn() {
        Vector3f behind = new Vector3f(0, 0, 20);
        assertFalse(volume.measure(behind, behind, 8));
        Vector3f behindToTheSide = new Vector3f(20, 0, 6);
        assertFalse(volume.measure(behindToTheSide, behindToTheSide, 4));
    }

    @Test
    void aLightReachingRoundTheCameraCoversTheWholeScreen() {
        Vector3f round = new Vector3f(1, 2, -3);
        assertTrue(volume.measure(round, round, 8));
        assertTrue(volume.wholeScreen());
        Vector3f behindButReachingPastTheEye = new Vector3f(6, 0, 2);
        assertTrue(volume.measure(behindButReachingPastTheEye, behindButReachingPastTheEye, 4));
        assertTrue(volume.wholeScreen());
    }

    @Test
    void aSegmentReachesTheRectanglesOfBothItsEnds() {
        Vector3f first = new Vector3f(-10, 0, -20);
        Vector3f second = new Vector3f(10, 5, -30);
        LightVolume firstEnd = new LightVolume();
        LightVolume secondEnd = new LightVolume();
        assertTrue(firstEnd.measure(first, first, 3));
        assertTrue(secondEnd.measure(second, second, 3));
        assertTrue(volume.measure(first, second, 3));
        assertFalse(volume.wholeScreen());
        assertEquals(Math.min(firstEnd.leastX(), secondEnd.leastX()), volume.leastX(), SLOPE_TOLERANCE);
        assertEquals(Math.max(firstEnd.mostX(), secondEnd.mostX()), volume.mostX(), SLOPE_TOLERANCE);
        assertEquals(Math.min(firstEnd.leastY(), secondEnd.leastY()), volume.leastY(), SLOPE_TOLERANCE);
        assertEquals(Math.max(firstEnd.mostY(), secondEnd.mostY()), volume.mostY(), SLOPE_TOLERANCE);
        assertHolds(volume, reachOf(first, second, 3), new Vector3f());
    }

    @Test
    void aSegmentPassingBesideTheCameraCoversTheWholeScreen() {
        assertTrue(volume.measure(new Vector3f(3, 0, -10), new Vector3f(3, 0, 10), 2));
        assertTrue(volume.wholeScreen());
    }

    @Test
    void aSpotLightsNarrowConeReachesLessOfTheScreenThanItsReachYetHoldsAllOfIt() {
        Vector3f apex = new Vector3f(2, 6, -20);
        Vector3f down = new Vector3f(0, -1, 0);
        float outer = (float) Math.toRadians(20);
        assertTrue(volume.measureCone(apex, down, 12, outer, 0));
        assertFalse(volume.wholeScreen());
        assertHolds(volume, coneOf(apex, down, 12, outer), new Vector3f());
        LightVolume round = new LightVolume();
        round.measure(apex, apex, 12);
        assertTrue(area(volume) < area(round) / 2, "a cone of 20 degrees takes under half its reach's rectangle");
    }

    /** A light without a lens is measured by the sphere round its cone to the bit; a lens widens that, in square. */
    @Test
    void aLensWidensTheSphereRoundTheConeAndNoneLeavesItAsItIs() {
        Vector3f apex = new Vector3f(2, 6, -40);
        Vector3f aim = new Vector3f(0.6F, -0.8F, 0);
        float outer = (float) Math.toRadians(42);
        float radius = 32 / (2F * (float) Math.cos(outer));
        Vector3f middle = new Vector3f(aim).mul(radius).add(apex);
        LightVolume round = new LightVolume();
        round.measure(middle, middle, radius);
        volume.measureCone(apex, aim, 32, outer, 0);
        assertEquals(List.of(round.leastX(), round.leastY(), round.mostX(), round.mostY(), round.nearDepth(),
            round.depth(), round.ballRadius()), List.of(volume.leastX(), volume.leastY(), volume.mostX(),
            volume.mostY(), volume.nearDepth(), volume.depth(), volume.ballRadius()));
        volume.measureCone(apex, aim, 32, outer, 0.5F);
        assertEquals(Math.hypot(radius, 0.5) + LightVolume.BOB_MARGIN, volume.ballRadius(), SLOPE_TOLERANCE);
    }

    @Test
    void aSpotLightsWideConeKeepsItsReachRoundIt() {
        Vector3f apex = new Vector3f(2, 6, -20);
        assertTrue(volume.measureCone(apex, new Vector3f(1, 0, 0), 6, (float) Math.toRadians(75), 0));
        LightVolume round = new LightVolume();
        round.measure(apex, apex, 6);
        assertEquals(round.leastX(), volume.leastX(), SLOPE_TOLERANCE);
        assertEquals(round.mostX(), volume.mostX(), SLOPE_TOLERANCE);
        assertEquals(round.leastY(), volume.leastY(), SLOPE_TOLERANCE);
        assertEquals(round.mostY(), volume.mostY(), SLOPE_TOLERANCE);
        assertEquals(round.depth(), volume.depth(), SLOPE_TOLERANCE);
    }

    @Test
    void theQuadStillHoldsTheLightSeenFromAnEyeMovedByTheViewBobbing() {
        Vector3f first = new Vector3f(0.5F, -1, -3);
        Vector3f second = new Vector3f(-2, -1.5F, -12);
        assertTrue(volume.measure(first, second, 2));
        assertFalse(volume.wholeScreen());
        List<Vector3f> reach = reachOf(first, second, 2);
        for (Vector3f eye : List.of(new Vector3f(0.1F, 0.1F, 0), new Vector3f(-0.1F, -0.1F, 0),
            new Vector3f(0.1F, -0.1F, 0), new Vector3f(-0.1F, 0.1F, 0))) {
            assertHolds(volume, reach, eye);
        }
    }

    /** Checks that every point, seen from {@code eye} in view space, crosses the rectangle's plane inside it. */
    private static void assertHolds(LightVolume volume, List<Vector3f> points, Vector3f eye) {
        float depth = volume.depth();
        for (Vector3f point : points) {
            float along = (-depth - eye.z) / (point.z - eye.z);
            float slopeX = (eye.x + (point.x - eye.x) * along) / depth;
            float slopeY = (eye.y + (point.y - eye.y) * along) / depth;
            String where = "point " + point + " seen from " + eye;
            assertTrue(slopeX >= volume.leastX() - SLOPE_TOLERANCE && slopeX <= volume.mostX() + SLOPE_TOLERANCE,
                where + " crosses outside the rectangle's sides");
            assertTrue(slopeY >= volume.leastY() - SLOPE_TOLERANCE && slopeY <= volume.mostY() + SLOPE_TOLERANCE,
                where + " crosses outside the rectangle's top or bottom");
        }
    }

    /**
     * Points at the edge of the reach of a stretch between two ends: on the spheres round its ends and round its
     * middle, in directions spread evenly over the sphere.
     */
    private static List<Vector3f> reachOf(Vector3f first, Vector3f second, float reach) {
        List<Vector3f> points = new ArrayList<>();
        Vector3f middle = new Vector3f(first).lerp(second, 0.5F);
        for (int i = 0; i < DIRECTIONS; i++) {
            Vector3f direction = spread(i).mul(reach);
            points.add(new Vector3f(first).add(direction));
            points.add(new Vector3f(second).add(direction));
            points.add(new Vector3f(middle).add(direction));
        }
        return points;
    }

    /**
     * Points of the part of a spot light's reach within its cone: the apex, and on rings round the aim at the cone's
     * edge and half way to it, at its reach and half of it, and on the aim itself at its reach.
     */
    private static List<Vector3f> coneOf(Vector3f apex, Vector3f aim, float reach, float outerAngle) {
        boolean upright = Math.abs(aim.y) >= NEARLY_UP;
        Vector3f across = new Vector3f(aim).cross(upright ? 1 : 0, upright ? 0 : 1, 0).normalize();
        Vector3f up = new Vector3f(aim).cross(across).normalize();
        List<Vector3f> points = new ArrayList<>(List.of(new Vector3f(apex), new Vector3f(aim).mul(reach).add(apex)));
        for (int i = 0; i < DIRECTIONS; i++) {
            double turn = 2 * Math.PI * i / DIRECTIONS;
            for (float angle : new float[] {outerAngle, outerAngle / 2}) {
                Vector3f direction = new Vector3f(across).mul((float) (Math.sin(angle) * Math.cos(turn)))
                    .add(new Vector3f(up).mul((float) (Math.sin(angle) * Math.sin(turn))))
                    .add(new Vector3f(aim).mul((float) Math.cos(angle)));
                points.add(new Vector3f(direction).mul(reach).add(apex));
                points.add(new Vector3f(direction).mul(reach / 2).add(apex));
            }
        }
        return points;
    }

    /** The area of a volume's rectangle, in square slopes. */
    private static float area(LightVolume volume) {
        return (volume.mostX() - volume.leastX()) * (volume.mostY() - volume.leastY());
    }

    /** The {@code i}th of {@link #DIRECTIONS} directions spread evenly over a sphere, of unit length. */
    private static Vector3f spread(int i) {
        double height = 1 - 2 * (i + 0.5) / DIRECTIONS;
        double round = Math.sqrt(1 - height * height);
        double turn = i * Math.PI * (3 - Math.sqrt(5));
        return new Vector3f((float) (round * Math.cos(turn)), (float) height, (float) (round * Math.sin(turn)));
    }
}

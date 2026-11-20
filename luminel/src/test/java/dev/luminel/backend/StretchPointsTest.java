package dev.luminel.backend;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.lights.DrawnLight;
import org.junit.jupiter.api.Test;

/**
 * The points standing in for a light's stretch where a backend draws only round lights: one for a point light, and
 * for a segment both ends and enough between that no two are more than half the reach apart, but never more than the
 * most one light may become.
 */
class StretchPointsTest {
    /** How closely a place must match, in blocks. */
    private static final double CLOSE = 1e-9;

    @Test
    void aPointLightIsOnePointWhereItIs() {
        Stretch point = new Stretch(1, 2, 3, 1, 2, 3, 8);
        assertEquals(1, StretchPoints.count(point));
        assertArrayEquals(new double[] {1, 2, 3}, placed(point, 0, 1), CLOSE);
    }

    @Test
    void aSegmentRunsFromEndToEndWithNoGapOverHalfItsReach() {
        Stretch segment = new Stretch(0, 64, 0, 6, 64, 0, 8);
        int count = StretchPoints.count(segment);
        assertEquals(3, count);
        assertArrayEquals(new double[] {0, 64, 0}, placed(segment, 0, count), CLOSE);
        assertArrayEquals(new double[] {3, 64, 0}, placed(segment, 1, count), CLOSE);
        assertArrayEquals(new double[] {6, 64, 0}, placed(segment, 2, count), CLOSE);
    }

    @Test
    void aLongSegmentOfShortReachIsCappedStillReachingBothEnds() {
        Stretch segment = new Stretch(0, 0, 0, 0, 0, 64, 1);
        int count = StretchPoints.count(segment);
        assertEquals(StretchPoints.MOST_POINTS, count);
        assertArrayEquals(new double[] {0, 0, 0}, placed(segment, 0, count), CLOSE);
        assertArrayEquals(new double[] {0, 0, 64}, placed(segment, count - 1, count), CLOSE);
    }

    @Test
    void justOverHalfTheReachTakesAnotherPoint() {
        Stretch segment = new Stretch(0, 0, 0, 4.01, 0, 0, 8);
        int count = StretchPoints.count(segment);
        assertEquals(3, count);
        assertTrue(4.01 / (count - 1) <= 8 * StretchPoints.SPACING_OF_REACH);
    }

    @Test
    void eachPointOfAStretchWhoseColourRunsTakesTheColourWhereItLies() {
        Stretch segment = new Stretch(0, 64, 0, 6, 64, 0, 8, 0x0000FF);
        int count = StretchPoints.count(segment);
        float[] colour = new float[3];
        segment.colourAlong(StretchPoints.share(0, count), colour);
        assertArrayEquals(new float[] {1F, 1F, 1F}, colour, "white at the first end");
        segment.colourAlong(StretchPoints.share(1, count), colour);
        assertArrayEquals(new float[] {0.5F, 0.5F, 1F}, colour, "half way to blue at the middle");
        segment.colourAlong(StretchPoints.share(2, count), colour);
        assertArrayEquals(new float[] {0F, 0F, 1F}, colour, "blue at the second end");
    }

    private static double[] placed(DrawnLight light, int index, int count) {
        double[] at = new double[3];
        StretchPoints.place(light, index, count, at);
        return at;
    }

    /** A light along a stretch, white at its first end, facing every way, fully faded in. */
    private record Stretch(double x1, double y1, double z1, double x2, double y2, double z2, float reach,
        int endColour) implements DrawnLight {
        /** White throughout. */
        Stretch(double x1, double y1, double z1, double x2, double y2, double z2, float reach) {
            this(x1, y1, z1, x2, y2, z2, reach, 0xFFFFFF);
        }

        @Override
        public int colour() {
            return 0xFFFFFF;
        }

        @Override
        public float intensity() {
            return 1F;
        }

        @Override
        public boolean hasFacing() {
            return false;
        }

        @Override
        public double facingX() {
            return 0;
        }

        @Override
        public double facingY() {
            return 0;
        }

        @Override
        public double facingZ() {
            return 0;
        }

        @Override
        public float fade() {
            return 1F;
        }

        @Override
        public boolean shadows() {
            return false;
        }
    }
}

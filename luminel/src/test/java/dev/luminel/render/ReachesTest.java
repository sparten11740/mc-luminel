package dev.luminel.render;

import static dev.luminel.render.LightBlocks.Ends.AS_SET;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.BlockBox;
import dev.luminel.lights.DrawnLight;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The boxes a frame's lights reach through, which the second pass is left out by: a box meets them where it meets one
 * light's stretch, with its stand-in box, grown by that light's reach, touching counting, and no other.
 */
class ReachesTest {
    @Test
    void aBoxMeetsAPointsReachAndNothingPastIt() {
        Reaches reaches = Reaches.of(List.of(new TestLight(0, 64, 0, 0, 64, 0, 6)), AS_SET);
        assertTrue(reaches.meet(5, 64, 0, 6, 65, 1), "within reach");
        assertTrue(reaches.meet(6, 64, 0, 7, 65, 1), "touching its reach");
        assertFalse(reaches.meet(6.01, 64, 0, 7, 65, 1), "just past it east");
        assertFalse(reaches.meet(-1, 70.01, -1, 1, 71, 1), "just past it above");
        assertTrue(reaches.meet(-100, -100, -100, 100, 100, 100), "a box holding it");
    }

    @Test
    void aStretchReachesFromEitherEnd() {
        Reaches reaches = Reaches.of(List.of(new TestLight(10, 64, 0, 0, 64, 0, 2)), AS_SET);
        assertTrue(reaches.meet(11.5, 64, 0, 12, 64, 0), "past its first end");
        assertTrue(reaches.meet(-2, 64, 0, -1.5, 64, 0), "past its second end");
        assertFalse(reaches.meet(5, 67, 0, 6, 68, 0), "beside its middle, past its reach");
    }

    @Test
    void aBoxBetweenTwoLightsMeetsNeitherThoughTheBoxHoldingThemAllHoldsIt() {
        Reaches reaches = Reaches.of(List.of(new TestLight(0, 64, 0, 0, 64, 0, 2),
            new TestLight(20, 64, 20, 20, 64, 20, 2)), AS_SET);
        assertFalse(reaches.meet(9, 63, 9, 11, 65, 11), "between them");
        assertTrue(reaches.meet(19, 63, 19, 21, 65, 21), "round the second");
        assertArrayEquals(new double[] {-2, 62, -2, 22, 66, 22}, reaches.all(), "the box holding them all");
    }

    @Test
    void aLightsStandInBoxReachesAsFarAsItself() {
        Reaches reaches = Reaches.of(List.of(new TestLight(0.5, 64.5, 0.5, 0.5, 64.5, 0.5, 2,
            BlockBox.of(0, 64, 0, 9, 64, 0))), AS_SET);
        assertTrue(reaches.meet(11.5, 64, 0, 12, 65, 1), "past the box's far end, within reach of it");
        assertFalse(reaches.meet(12.01, 64, 0, 13, 65, 1), "past that reach");
    }

    @Test
    void noLightMeetsNothing() {
        assertFalse(Reaches.of(List.of(), AS_SET).meet(-1e9, -1e9, -1e9, 1e9, 1e9, 1e9));
    }

    @Test
    void aFrameTakenAfterAnotherReachesThroughItsOwnBoxesAlone() {
        Reaches reaches = Reaches.of(List.of(new TestLight(0, 64, 0, 0, 64, 0, 2),
            new TestLight(20, 64, 20, 20, 64, 20, 2)), AS_SET);
        reaches.take(List.of(new TestLight(40, 64, 0, 40, 64, 0, 2)), AS_SET);
        assertTrue(reaches.meet(39, 63, -1, 41, 65, 1), "round the new light");
        assertFalse(reaches.meet(19, 63, 19, 21, 65, 21), "round a light of the frame before");
        assertArrayEquals(new double[] {38, 62, -2, 42, 66, 2}, reaches.all(), "the box holding the new light alone");
        reaches.take(List.of(), AS_SET);
        assertFalse(reaches.meet(-1e9, -1e9, -1e9, 1e9, 1e9, 1e9), "none taken");
    }

    /** A light as a backend is handed it, facing every way. */
    private record TestLight(double x1, double y1, double z1, double x2, double y2, double z2, float reach,
        BlockBox standInBox) implements DrawnLight {
        /** A light standing in for no box. */
        TestLight(double x1, double y1, double z1, double x2, double y2, double z2, float reach) {
            this(x1, y1, z1, x2, y2, z2, reach, null);
        }

        @Override
        public int color() {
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

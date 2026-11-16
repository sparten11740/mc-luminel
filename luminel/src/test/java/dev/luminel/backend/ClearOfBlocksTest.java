package dev.luminel.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.lights.DrawnLight;
import org.junit.jupiter.api.Test;

/**
 * How far behind a facing light a backend whose shadows count the light's own block may draw it from: as far as it
 * would in the open, just short of a wall behind it, a little before a strip lying on a block's face itself whichever
 * way the face looks, as far as in the open for a strip run into a corner, ending on the face of the wall it meets,
 * and nowhere for a strip set into a block, each by where its ends, a little in, and middle would lie.
 */
class ClearOfBlocksTest {
    /** How far behind its strip Veil's backend draws an area light in the open, in blocks. */
    private static final double FURTHEST = 0.5;
    /** The least it may be: a little before the strip, for a strip lying on a face. */
    private static final double NEAREST = -1.0 / 32;
    /** How closely a distance must match, in blocks. */
    private static final double CLOSE = 1e-9;
    /** How near the wall a strip before it must be drawn from, in blocks: within a few times the margin. */
    private static final double NEAR_THE_WALL = 4 * ClearOfBlocks.WALL_MARGIN;
    /** A wall of blocks that stop light, one thick at x 13, every other block open. */
    private static final ClearOfBlocks.Blocks WALL_AT_13 = (x, y, z) -> Math.floor(x) == 13;

    @Test
    void aStripInTheOpenIsDrawnFromHalfABlockBehind() {
        Strip strip = new Strip(5.5, 1, 0, 5.5, 1, 4, -1, 0, 0);
        assertEquals(FURTHEST, behind(strip), CLOSE);
    }

    @Test
    void aStripATenthOffAWallIsDrawnFromJustShortOfTheWall() {
        double drawnAt = 12.9 + behind(new Strip(12.9, 1, 0, 12.9, 1, 4, -1, 0, 0));
        assertTrue(drawnAt < 13 && drawnAt > 13 - NEAR_THE_WALL, "drawn at x " + drawnAt);
    }

    @Test
    void aStripOnAFaceIsDrawnFromJustBeforeItWhicheverWayTheFaceLooks() {
        double west = 13 + behind(new Strip(13, 1, 0, 13, 1, 4, -1, 0, 0));
        double east = 14 - behind(new Strip(14, 1, 0, 14, 1, 4, 1, 0, 0));
        assertTrue(west < 13 && west >= 13 + NEAREST, "west face drawn at x " + west);
        assertTrue(east >= 14 && east <= 14 - NEAREST, "east face drawn at x " + east);
    }

    @Test
    void aStripRunIntoACornerEndingOnTheNextWallsFaceKeepsItsPlace() {
        assertEquals(FURTHEST, behind(new Strip(10.75, 1, 4.1, 13, 1, 4.1, 0, 0, 1)), CLOSE);
    }

    @Test
    void aStripSetIntoAWallIsDrawnFromNowhere() {
        assertTrue(Double.isNaN(behind(new Strip(13.4, 1, 0, 13.4, 1, 4, -1, 0, 0))));
    }

    @Test
    void aStripWhoseMiddleRunsThroughAWallIsDrawnFromNowhere() {
        assertTrue(Double.isNaN(behind(new Strip(11, 1, 1, 15, 1, 1, 0, 0, 1))));
    }

    private static double behind(Strip strip) {
        return ClearOfBlocks.behind(strip, FURTHEST, NEAREST, WALL_AT_13);
    }

    /** A white strip along a stretch, facing one way, fully faded in. */
    private record Strip(double x1, double y1, double z1, double x2, double y2, double z2, double facingX,
        double facingY, double facingZ) implements DrawnLight {
        @Override
        public int colour() {
            return 0xFFFFFF;
        }

        @Override
        public float intensity() {
            return 1F;
        }

        @Override
        public float reach() {
            return 8F;
        }

        @Override
        public boolean hasFacing() {
            return true;
        }

        @Override
        public float fade() {
            return 1F;
        }

        @Override
        public boolean shadows() {
            return true;
        }
    }
}

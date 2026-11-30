package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.lights.BlockCells;
import dev.luminel.lights.DrawnLight;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Where a light standing in is drawn: where set, but where it was while a block it came to lie in or left gives off
 * light the terrain does not show yet, until it does; a light moved within its blocks, new, or not standing in is
 * drawn where set.
 */
class HeldEndsTest {
    private static final long[] RUN = {BlockCells.of(0, 0, 0), BlockCells.of(1, 0, 0)};
    private static final long[] LONGER = {BlockCells.of(0, 0, 0), BlockCells.of(1, 0, 0), BlockCells.of(2, 0, 0)};
    private static final double[] SHORT_ENDS = {0, 0.04, 0.5, 2, 0.04, 0.5};
    private static final double[] LONG_ENDS = {0, 0.04, 0.5, 3, 0.04, 0.5};

    private final HeldEnds held = new HeldEnds();
    /** The blocks whose light the terrain does not show yet. */
    private final Set<Long> unshown = new HashSet<>();

    private void frame(DrawnLight... lights) {
        held.frame(List.of(lights), block -> !unshown.contains(block));
    }

    private double[] drawn(DrawnLight light) {
        double[] ends = new double[6];
        held.into(light, ends);
        return ends;
    }

    @Test
    void aRunLengthenedOverABlockTheTerrainDoesNotShowYetIsDrawnWhereItWasUntilItDoes() {
        Strip strip = new Strip(SHORT_ENDS, RUN, true);
        frame(strip);
        unshown.add(LONGER[2]);
        strip.set(LONG_ENDS, LONGER);
        frame(strip);
        assertArrayEquals(SHORT_ENDS, drawn(strip), "the placed block not shown yet");
        assertTrue(held.holds(strip));
        frame(strip);
        assertArrayEquals(SHORT_ENDS, drawn(strip), "nor in the next frame");
        unshown.clear();
        frame(strip);
        assertArrayEquals(LONG_ENDS, drawn(strip), "shown");
        assertFalse(held.holds(strip));
    }

    @Test
    void aRunShortenedOffABlockTheTerrainStillShowsIsDrawnWhereItWasUntilItShowsItGone() {
        Strip strip = new Strip(LONG_ENDS, LONGER, true);
        frame(strip);
        unshown.add(LONGER[2]);
        strip.set(SHORT_ENDS, RUN);
        frame(strip);
        assertArrayEquals(LONG_ENDS, drawn(strip));
        unshown.clear();
        frame(strip);
        assertArrayEquals(SHORT_ENDS, drawn(strip));
    }

    @Test
    void aRunLengthenedOverABlockShownIsDrawnWhereSet() {
        Strip strip = new Strip(SHORT_ENDS, RUN, true);
        frame(strip);
        unshown.add(RUN[0]);
        strip.set(LONG_ENDS, LONGER);
        frame(strip);
        assertArrayEquals(LONG_ENDS, drawn(strip), "a change waiting only for a block it lay in already");
    }

    @Test
    void aLightMovedWithinItsBlocksIsDrawnWhereSet() {
        Strip strip = new Strip(SHORT_ENDS, RUN, true);
        frame(strip);
        unshown.add(RUN[1]);
        double[] nudged = SHORT_ENDS.clone();
        nudged[3] = 1.9;
        strip.set(nudged, RUN);
        frame(strip);
        assertArrayEquals(nudged, drawn(strip));
    }

    @Test
    void aLightNewOrNotStandingInIsDrawnWhereSet() {
        unshown.add(LONGER[2]);
        Strip strip = new Strip(LONG_ENDS, LONGER, true);
        frame(strip);
        assertArrayEquals(LONG_ENDS, drawn(strip), "new");
        Strip plain = new Strip(SHORT_ENDS, RUN, false);
        frame(plain);
        plain.set(LONG_ENDS, LONGER);
        frame(plain);
        assertArrayEquals(LONG_ENDS, drawn(plain), "not standing in");
    }

    @Test
    void aLightGoneIsForgotten() {
        Strip strip = new Strip(SHORT_ENDS, RUN, true);
        frame(strip);
        frame();
        unshown.add(LONGER[2]);
        strip.set(LONG_ENDS, LONGER);
        frame(strip);
        assertArrayEquals(LONG_ENDS, drawn(strip), "back as new");
    }

    /** A light standing in, or placed not to, whose ends and blocks a test sets; StandInsKeptTest's too. */
    static final class Strip implements DrawnLight {
        private double[] ends;
        private long[] blocks;
        private final boolean standsIn;

        Strip(double[] ends, long[] blocks, boolean standsIn) {
            this.ends = ends;
            this.blocks = blocks;
            this.standsIn = standsIn;
        }

        void set(double[] movedTo, long[] lyingIn) {
            ends = movedTo;
            blocks = lyingIn;
        }

        @Override
        public double x1() {
            return ends[0];
        }

        @Override
        public double y1() {
            return ends[1];
        }

        @Override
        public double z1() {
            return ends[2];
        }

        @Override
        public double x2() {
            return ends[3];
        }

        @Override
        public double y2() {
            return ends[4];
        }

        @Override
        public double z2() {
            return ends[5];
        }

        @Override
        public int colour() {
            return 0xFF3030;
        }

        @Override
        public float intensity() {
            return 1F;
        }

        @Override
        public float reach() {
            return 12F;
        }

        @Override
        public boolean hasFacing() {
            return true;
        }

        @Override
        public double facingX() {
            return 0;
        }

        @Override
        public double facingY() {
            return 1;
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

        @Override
        public long[] standInBlocks() {
            return standsIn ? blocks : BlockCells.NONE;
        }

        @Override
        public boolean placedStandingIn() {
            return standsIn;
        }
    }
}

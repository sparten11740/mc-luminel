package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.lights.BlockCells;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The game's light without the blocks lights stand in for, as the client keeps it: only blocks giving off light, the
 * nearest first up to the most, each cluster worked out once and again only once a change near it has rested; a light
 * takes its blocks over gradually from the frame the result is shown; blocks beyond the grid or the most are out of
 * range.
 */
class StandInsKeptTest {
    private static final long LAMP = BlockCells.of(8, 8, 8);
    private static final long FAR_LAMP = BlockCells.of(40, 8, 8);
    private static final long STONE = BlockCells.of(10, 8, 8);
    private static final long FRAME_NANOS = 16_000_000L;
    /** How close two shares of a light's take-over must be to count as the same. */
    private static final float CLOSE = 1e-6F;

    /** The blocks of the tests' level that give off light, each with its level; all else is air. */
    private final Map<Long, Integer> lamps = new HashMap<>(Map.of(LAMP, 12, FAR_LAMP, 12));
    private long now;
    private int version;
    private final List<Long> candidates = new ArrayList<>();
    /** Whether the tests' level has its chunks loaded. */
    private boolean loaded = true;
    private final StandIns standIns = new StandIns();

    private final StandIns.Level level = new StandIns.Level() {
        @Override
        public int stored(int x, int y, int z) {
            int most = 0;
            for (Map.Entry<Long, Integer> lamp : lamps.entrySet()) {
                long at = lamp.getKey();
                most = Math.max(most, lamp.getValue() - Math.abs(BlockCells.x(at) - x) - Math.abs(BlockCells.y(at) - y)
                    - Math.abs(BlockCells.z(at) - z));
            }
            return most;
        }

        @Override
        public int traits(int x, int y, int z) {
            return LightWithout.traits(1, lamps.getOrDefault(BlockCells.of(x, y, z), 0), false);
        }

        @Override
        public boolean passes(int x, int y, int z, int way) {
            return true;
        }

        @Override
        public boolean loaded(int x, int z) {
            return loaded;
        }

        @Override
        public void read(int sectionX, int sectionY, int sectionZ, byte[] into) {
        }
    };

    /** Draws frames from a camera beside the lamp, each with the candidates as they stand. */
    private void frames(int count) {
        for (int frame = 0; frame < count; frame++) {
            now += FRAME_NANOS;
            standIns.frame(candidates, version, level, 8.5, 8.5, 8.5, now, () -> now);
        }
    }

    private void candidates(Long... blocks) {
        candidates.clear();
        candidates.addAll(List.of(blocks));
        version++;
    }

    @Test
    void onlyBlocksThatGiveOffLightAreStoodInFor() {
        candidates(LAMP, STONE);
        frames(1);
        assertEquals(1, standIns.standsInFor(new long[] {LAMP, STONE}));
        assertEquals(0, standIns.standsInFor(new long[] {STONE}));
        assertNotNull(standIns.grid(), "the second grid, read whole in the first frame");
    }

    @Test
    void withNoBlockStoodInForThereIsNoGridToDrawWith() {
        candidates(STONE);
        frames(2);
        assertNull(standIns.grid());
        assertEquals(0, standIns.workedOut());
    }

    @Test
    void theLightIsWorkedOutOnceWhileTheBlocksAreTheSame() {
        candidates(LAMP);
        frames(100);
        assertEquals(1, standIns.workedOut());
        version++;
        frames(100);
        assertEquals(1, standIns.workedOut(), "the registry's blocks changed, but none that gives off light");
    }

    @Test
    void aClusterFarFromAnotherIsWorkedOutApart() {
        candidates(LAMP);
        frames(3);
        candidates(LAMP, FAR_LAMP);
        frames(3);
        assertEquals(2, standIns.workedOut(), "the far lamp alone, the near one's light kept");
        candidates(LAMP, FAR_LAMP, BlockCells.of(9, 8, 8));
        lamps.put(BlockCells.of(9, 8, 8), 12);
        version++;
        frames(3);
        assertEquals(3, standIns.workedOut(), "a lamp beside the near one, worked out with it");
    }

    @Test
    void aChangeOfTheGamesLightIsWorkedOutOnceItHasRested() {
        candidates(LAMP, FAR_LAMP);
        frames(3);
        assertEquals(2, standIns.workedOut());
        int rest = (int) (StandIns.REST_NANOS / FRAME_NANOS);
        for (int frame = 0; frame < 3 * rest + rest / 2; frame++) {
            standIns.lightChanged(0, 0, 0);
            frames(1);
        }
        assertEquals(2 + 3, standIns.workedOut(), "the game's light changing every frame for over three rests: three"
            + " times, and only the cluster whose light reaches that section");
        standIns.lightChanged(20, 20, 20);
        frames(2 * rest);
        assertEquals(2 + 3 + 1, standIns.workedOut(), "the last change of those, and none for light changing far off");
    }

    @Test
    void aLightTakesItsBlocksOverOnceTheLightWithoutThemIsShown() {
        long[] lampAndStone = {LAMP, STONE};
        assertEquals(0F, standIns.takenOver(lampAndStone), "before anything is worked out");
        candidates(LAMP);
        frames(1);
        assertEquals(0F, standIns.takenOver(lampAndStone), "shown from this frame");
        frames(5);
        assertEquals(5F * FRAME_NANOS / StandIns.TAKE_OVER_NANOS, standIns.takenOver(lampAndStone), CLOSE);
        frames(10);
        assertEquals(1F, standIns.takenOver(lampAndStone));
        assertEquals(0F, standIns.takenOver(new long[] {STONE}), "a block that gives off no light");
        long beside = BlockCells.of(9, 8, 8);
        lamps.put(beside, 12);
        candidates(LAMP, beside);
        frames(1);
        assertEquals(1F, standIns.takenOver(new long[] {LAMP}), "a lamp joining its cluster leaves it taken over");
        assertEquals(0F, standIns.takenOver(new long[] {beside}), "the lamp joining it, shown from this frame");
        candidates(beside);
        frames(1);
        assertEquals(0F, standIns.takenOver(new long[] {LAMP}), "a block no longer stood in for");
    }

    @Test
    void aLampsChunkArrivingHasItStoodInForFromTheNextFrame() {
        loaded = false;
        candidates(LAMP);
        frames(1);
        assertFalse(standIns.inRange(new long[] {LAMP}), "its chunk not loaded yet");
        loaded = true;
        standIns.chunkArrived(0, 0);
        frames(1);
        assertEquals(1, standIns.standsInFor(new long[] {LAMP}), "looked at again at once, not once a rest is over");
    }

    @Test
    void aBlockFarFromTheCameraIsOutOfRangeThoughItGivesOffLight() {
        long beyond = BlockCells.of(200, 8, 8);
        lamps.put(beyond, 12);
        candidates(LAMP, STONE, beyond);
        frames(1);
        assertTrue(standIns.inRange(new long[] {LAMP}));
        assertTrue(standIns.inRange(new long[] {STONE}), "in range, though it gives off no light");
        assertFalse(standIns.inRange(new long[] {beyond}), "beyond the grid round the camera");
        assertEquals(0, standIns.standsInFor(new long[] {beyond}));
    }

    @Test
    void theNearestBlocksAreStoodInForUpToTheMost() {
        List<Long> row = new ArrayList<>();
        for (int x = 0; x < StandIns.MOST_BLOCKS + 20; x++) {
            long block = BlockCells.of(-60 + x % 120, 8, 8 + x / 120);
            lamps.put(block, 12);
            row.add(block);
        }
        candidates(row.toArray(Long[]::new));
        frames(1);
        long[] all = row.stream().mapToLong(Long::longValue).toArray();
        assertEquals(StandIns.MOST_BLOCKS, standIns.standsInFor(all));
        assertEquals(1, standIns.standsInFor(new long[] {BlockCells.of(8, 8, 8)}), "the block the camera is in");
        long farthest = row.stream().max(Comparator.comparingDouble(block -> Math.abs(BlockCells.x(block) - 8.5)
            + Math.abs(BlockCells.z(block) - 8.5))).orElseThrow();
        assertFalse(standIns.inRange(new long[] {farthest}), "a lamp beyond the most is out of range");
    }
}

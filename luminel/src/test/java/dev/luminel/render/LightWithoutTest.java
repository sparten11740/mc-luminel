package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.lights.BlockCells;
import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The block light without a lamp, worked out as the game's light engine would on its removal: a lamp alone leaves the
 * dark, a torch beside it keeps its levels, a block lit round a wall stays as it was; the same in steps. The tests'
 * level is lit as the engine lights it: each block the most any source gives it, a level less a block round the walls.
 */
class LightWithoutTest {
    private static final int LAMP_LEVEL = 12;
    private static final int TORCH_LEVEL = 14;
    private static final long LAMP = BlockCells.of(0, 0, 0);

    /** The tests' sources with what each gives off, its walls, and its light as the engine would hold it. */
    private final Map<Long, Integer> sources = new HashMap<>();
    private final Set<Long> walls = new HashSet<>();

    private final LightWithout.Blocks level = new LightWithout.Blocks() {
        @Override
        public int stored(int x, int y, int z) {
            return lit(x, y, z, sources);
        }

        @Override
        public int traits(int x, int y, int z) {
            long block = BlockCells.of(x, y, z);
            return LightWithout.traits(walls.contains(block) ? 15 : 1, sources.getOrDefault(block, 0), false);
        }

        @Override
        public boolean passes(int x, int y, int z, int way) {
            return true;
        }
    };

    @Test
    void aLampAloneLeavesTheDark() {
        sources.put(LAMP, LAMP_LEVEL);
        Long2ByteMap lowered = LightWithout.lowered(level, new long[] {LAMP});
        assertEquals(0, lowered.get(LAMP), "the lamp's own block");
        assertEquals(0, lowered.get(BlockCells.of(3, 0, 0)), "a block the lamp lit at 9");
        assertEquals(0, lowered.get(BlockCells.of(5, 4, 2)), "a block the lamp lit at 1");
        assertFalse(lowered.containsKey(BlockCells.of(6, 4, 2)), "a block the lamp never lit");
    }

    @Test
    void aTorchBesideTheLampKeepsEveryLevelItGives() {
        sources.put(LAMP, LAMP_LEVEL);
        sources.put(BlockCells.of(10, 0, 0), TORCH_LEVEL);
        Long2ByteMap lowered = LightWithout.lowered(level, new long[] {LAMP});
        for (int x = -11; x <= 12; x++) {
            int withoutLamp = Math.max(0, TORCH_LEVEL - Math.abs(x - 10));
            int stored = level.stored(x, 0, 0);
            assertEquals(withoutLamp, lowered.containsKey(BlockCells.of(x, 0, 0))
                ? lowered.get(BlockCells.of(x, 0, 0)) : stored, "the light at x " + x + ", stored " + stored);
        }
        assertFalse(lowered.containsKey(BlockCells.of(6, 0, 0)), "a block the torch lights more than the lamp");
        assertTrue(lowered.containsKey(BlockCells.of(0, 0, 0)), "the lamp's own block, which the torch lights at 4");
    }

    @Test
    void workedInStepsItComesOutTheSame() {
        sources.put(LAMP, LAMP_LEVEL);
        sources.put(BlockCells.of(10, 0, 0), TORCH_LEVEL);
        Long2ByteMap atOnce = LightWithout.lowered(level, new long[] {LAMP});
        LightWithout stepped = new LightWithout();
        stepped.start(level, new long[] {LAMP});
        long[] clock = {0};
        int calls = 0;
        while (!stepped.work(() -> clock[0]++, clock[0] + 2)) {
            calls++;
        }
        assertTrue(calls > 10, "the work was spread over many calls: " + calls);
        assertEquals(atOnce, stepped.lowered());
        assertTrue(stepped.reached() > atOnce.size(), "the lamp's light reached blocks the torch lights brighter");
    }

    @Test
    void workedOutAfterAnotherClusterItComesOutTheSame() {
        long far = BlockCells.of(40, 3, 0);
        sources.put(LAMP, LAMP_LEVEL);
        sources.put(far, TORCH_LEVEL);
        sources.put(BlockCells.of(10, 0, 0), TORCH_LEVEL);
        Long2ByteMap fresh = LightWithout.lowered(level, new long[] {LAMP});
        LightWithout reused = new LightWithout();
        reused.start(level, new long[] {LAMP, far});
        reused.work(() -> 0L, 1L);
        Long2ByteMap larger = reused.lowered();
        reused.start(level, new long[] {LAMP});
        reused.work(() -> 0L, 1L);
        assertEquals(fresh, reused.lowered(), "the arrays a larger box left cleared before the next");
        assertTrue(larger.containsKey(BlockCells.of(40, 3, 0)), "the first cluster's map kept as it was");
    }

    @Test
    void aLargeBoxIsClearedInStepsBeforeAnyBlockIsRead() {
        int[] reads = {0};
        LightWithout.Blocks counted = new LightWithout.Blocks() {
            @Override
            public int stored(int x, int y, int z) {
                reads[0]++;
                return 0;
            }

            @Override
            public int traits(int x, int y, int z) {
                reads[0]++;
                return level.traits(x, y, z);
            }

            @Override
            public boolean passes(int x, int y, int z, int way) {
                return true;
            }
        };
        sources.put(LAMP, LAMP_LEVEL);
        LightWithout light = new LightWithout();
        light.start(counted, new long[] {LAMP, BlockCells.of(120, 0, 0)});
        assertFalse(light.work(() -> 1L, 0L), "no time left");
        assertEquals(0, reads[0], "a box of 151 by 31 by 31 blocks is still being cleared after a look's steps");
    }

    @Test
    void aSourceGivingNothingLowersNothing() {
        sources.put(BlockCells.of(10, 0, 0), TORCH_LEVEL);
        assertTrue(LightWithout.lowered(level, new long[] {LAMP}).isEmpty());
    }

    @Test
    void lightRoundAWallIsTakenOutAsFarAsItWent() {
        sources.put(LAMP, LAMP_LEVEL);
        for (int y = -20; y <= 20; y++) {
            for (int z = -20; z <= 20; z++) {
                walls.add(BlockCells.of(2, y, z));
            }
        }
        walls.remove(BlockCells.of(2, 0, 3));
        Long2ByteMap lowered = LightWithout.lowered(level, new long[] {LAMP});
        assertEquals(6, level.stored(3, 0, 3), "the lamp's light just past the gap in the wall");
        assertEquals(0, lowered.get(BlockCells.of(3, 0, 3)), "that block without the lamp");
        assertEquals(3, level.stored(3, 0, 0), "the lamp's light behind the wall, round by the gap");
        assertEquals(0, lowered.get(BlockCells.of(3, 0, 0)), "that block without the lamp");
        assertFalse(lowered.containsKey(BlockCells.of(2, 0, 0)), "the wall itself, which holds no light");
    }

    /** The light the engine would hold at a block: the most any source gives it by the shortest way round the walls. */
    private int lit(int x, int y, int z, Map<Long, Integer> from) {
        return litAll(from).getOrDefault(BlockCells.of(x, y, z), 0);
    }

    private Map<Long, Integer> cached;
    private int cachedFor;

    /** Every lit block's light, flooded from the sources a level at a time. */
    private Map<Long, Integer> litAll(Map<Long, Integer> from) {
        if (cached != null && cachedFor == from.hashCode() + walls.size()) {
            return cached;
        }
        Map<Long, Integer> light = new HashMap<>(from);
        for (int level = 15; level > 1; level--) {
            spreadLevel(light, level);
        }
        cached = light;
        cachedFor = from.hashCode() + walls.size();
        return light;
    }

    /** Spreads the light of every block lit at that level to the blocks beside it, a level less. */
    private void spreadLevel(Map<Long, Integer> light, int level) {
        for (Map.Entry<Long, Integer> entry : Map.copyOf(light).entrySet()) {
            if (entry.getValue() == level) {
                spread(light, entry.getKey(), level - 1);
            }
        }
    }

    private void spread(Map<Long, Integer> light, long block, int level) {
        int x = BlockCells.x(block);
        int y = BlockCells.y(block);
        int z = BlockCells.z(block);
        long[] beside = {BlockCells.of(x, y + 1, z), BlockCells.of(x, y - 1, z), BlockCells.of(x, y, z - 1),
            BlockCells.of(x, y, z + 1), BlockCells.of(x - 1, y, z), BlockCells.of(x + 1, y, z)};
        for (long neighbour : beside) {
            if (!walls.contains(neighbour)) {
                light.merge(neighbour, level, Math::max);
            }
        }
    }
}

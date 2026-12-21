package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.lights.BlockCells;
import dev.luminel.lights.DrawnLight;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * The table of the blocks the frame's lights standing in lie in: a stretch lies in each block it passes through a 64th
 * inside, behind a face before a side where its part inside lies less than a 16th from it, and the table holds each
 * such block of every light written placed standing in, at the ends drawn, and no other.
 */
class OwnBlocksTest {
    /** A camera away from the world's origin, its block (100, 70, -41). */
    private static final double[] CAMERA = {100.5, 70.25, -40.75};
    private static final int[] CAMERA_BLOCK = {100, 70, -41};
    /** How far off a block's shrunk face a stretch must pass for the reference to be sure which side, in blocks. */
    private static final double SURE = 1e-9;
    private static final int DOWN = 0;
    private static final int UP = 1;
    private static final int NORTH = 2;
    private static final int SOUTH = 3;
    private static final int WEST = 4;
    private static final int EAST = 5;
    /** How far either way of the camera a run of the full table's lights reaches along x, in blocks. */
    private static final int LONG_RUN = 250;

    @Test
    void aStretchLiesInEveryBlockItPassesAt64thInsideAndNoOther() {
        Random random = new Random(3);
        int lying = 0;
        for (int at = 0; at < 20_000; at++) {
            double[] ends = new double[6];
            for (int axis = 0; axis < 3; axis++) {
                ends[axis] = -2 + 5 * random.nextDouble();
                ends[axis + 3] = random.nextInt(4) == 0 ? ends[axis] : -2 + 5 * random.nextDouble();
            }
            Map<Long, Integer> listed = listed(OwnBlocks.blocksOf(ends, 0, 1));
            for (int column = 0; column < 49; column++) {
                lying += checkColumn(ends, column / 7 - 3, column % 7 - 3, listed);
            }
            assertTrue(listed.isEmpty(), "listed beyond the blocks round it: " + listed.keySet());
        }
        assertTrue(lying > 20_000, lying + " blocks lain in");
    }

    @Test
    void aStretchOnAFaceLiesInNeitherBlockAndA64thInsideInOne() {
        assertEquals(0, kinds(new double[] {-1, 1, 0.5, 2, 1, 0.5}, 0, 0, 0), "lying on a face");
        assertEquals(0, kinds(new double[] {-1, 1, 0.5, 2, 1, 0.5}, 0, 1, 0), "nor the block above");
        assertTrue((kinds(new double[] {-1, 1 - OwnBlocks.IN_BLOCK, 0.5, 2, 1 - OwnBlocks.IN_BLOCK, 0.5}, 0, 0, 0) & 1)
            != 0, "a 64th inside");
        assertEquals(0, kinds(new double[] {0.5, 1, 0.5, 0.5, 1, 0.5}, 0, 0, 0), "a point on a face");
        assertTrue((kinds(new double[] {0.5, 0.5, 0.5, 0.5, 0.5, 0.5}, 0, 0, 0) & 1) != 0, "a point");
        assertEquals(0, kinds(new double[] {0, 0.5, 0.5, 1, 0.5, 0.5}, 1, 0, 0), "ending on the next block's face");
        assertTrue((kinds(new double[] {0, 0.5, 0.5, 1 + OwnBlocks.IN_BLOCK, 0.5, 0.5}, 1, 0, 0) & 1) != 0,
            "ending a 64th inside it");
    }

    @Test
    void aStretchLiesBehindAFaceBeforeASideWhereItsPartInsideLiesLessThanA16thFromIt() {
        double over = 1 / 32.0;
        assertEquals(sides(DOWN), kinds(new double[] {-2, over, 0.5, 3, over, 0.5}, 0, 0, 0) >> 1,
            "a strip a 32nd over a carpet's floor lies behind its top");
        assertEquals(sides(UP), kinds(new double[] {-2, 1 - over, 0.5, 3, 1 - over, 0.5}, 0, 0, 0) >> 1,
            "under a ceiling, behind a face before the top");
        assertEquals(sides(NORTH), kinds(new double[] {-2, 0.5, over, 3, 0.5, over}, 0, 0, 0) >> 1, "on a wall");
        assertEquals(sides(SOUTH, EAST), kinds(new double[] {1 - over, 0.5, 1 - over, 1 - over, 3, 1 - over}, 0, 0, 0)
            >> 1, "up an edge");
        assertEquals(sides(WEST, DOWN), kinds(new double[] {over, over, -1, over, over, 2}, 0, 0, 0) >> 1,
            "along the foot of a wall");
        assertEquals(1, kinds(new double[] {-2, 1 / 8.0, 0.5, 3, 1 / 8.0, 0.5}, 0, 0, 0),
            "an eighth over the floor, in front of a carpet's top");
        assertEquals(1, kinds(new double[] {-2, 1 / 16.0, 0.5, 3, 1 / 16.0, 0.5}, 0, 0, 0), "level with it");
        assertEquals(1, kinds(new double[] {0.5, -2, 0.5, 0.5, 3, 0.5}, 0, 0, 0),
            "straight through the block, level with the face where nearest it");
        assertEquals(sides(DOWN), kinds(new double[] {0.5, -2, 0.5, 0.5, over, 0.5}, 0, 0, 0) >> 1,
            "ending under the face");
        assertEquals(sides(DOWN), kinds(new double[] {-1, over, 0.5, 1.5, 1.5 * over, 0.5}, 0, 0, 0) >> 1,
            "rising under the face");
    }

    @Test
    void theTableHoldsTheBlocksOfTheLightsWrittenStandingInAtTheirEndsAsDrawn() {
        DrawnLight strip = new HeldEndsTest.Strip(new double[] {100, 70 + 1 / 32.0, -40.5, 103, 70 + 1 / 32.0, -40.5},
            BlockCells.NONE, true);
        DrawnLight plain = new HeldEndsTest.Strip(new double[] {90.5, 70.5, -30.5, 90.5, 70.5, -30.5}, BlockCells.NONE,
            false);
        double[] drawnAt = {200.5, 70.5, -40.5, 200.5, 70.5, -40.5};
        OwnBlocks table = new OwnBlocks();
        table.frame(written(List.of(strip, plain), List.of(ends(strip), ends(plain))), CAMERA[0], CAMERA[1],
            CAMERA[2]);
        for (int x = 0; x < 3; x++) {
            assertTrue(held(table, 100 + x, 70, -41, OwnBlocks.LIES_IN), "the strip's block " + x);
            assertTrue(held(table, 100 + x, 70, -41, OwnBlocks.BEHIND_SIDE + DOWN), "behind a face before its floor");
            assertFalse(held(table, 100 + x, 70, -41, OwnBlocks.BEHIND_SIDE + UP), "not before its top");
        }
        assertFalse(held(table, 103, 70, -41, OwnBlocks.LIES_IN), "where it ends");
        assertFalse(held(table, 100, 69, -41, OwnBlocks.LIES_IN), "the floor under it");
        assertFalse(held(table, 90, 70, -31, OwnBlocks.LIES_IN), "a light not standing in");
        table.frame(written(List.of(strip), List.of(drawnAt)), CAMERA[0], CAMERA[1], CAMERA[2]);
        assertTrue(held(table, 200, 70, -41, OwnBlocks.LIES_IN), "where it is drawn");
        assertFalse(held(table, 100, 70, -41, OwnBlocks.LIES_IN), "not where it is set");
        table.frame(written(List.of(), List.of()), CAMERA[0], CAMERA[1], CAMERA[2]);
        assertEquals(0, table.slots(), "none written, no table");
        table.frame(written(List.of(strip), List.of(ends(strip))), CAMERA[0], CAMERA[1], CAMERA[2]);
        table.none();
        assertFalse(held(table, 100, 70, -41, OwnBlocks.LIES_IN), "a frame the stand-in shader does not draw");
    }

    @Test
    void theHalfCompositeLetsOwnBlocksGoOnlyWhereTheTableHoldsAnyAndTheSkipIsOn() {
        DrawnLight strip = new HeldEndsTest.Strip(new double[] {100, 70 + 1 / 32.0, -40.5, 103, 70 + 1 / 32.0, -40.5},
            BlockCells.NONE, true);
        DrawnLight plain = new HeldEndsTest.Strip(new double[] {90.5, 70.5, -30.5, 90.5, 70.5, -30.5}, BlockCells.NONE,
            false);
        OwnBlocks table = new OwnBlocks();
        assertEquals(DepthGpu.HalfStep.COMPOSITE, table.composite(true), "before any frame, the lean one");
        table.frame(written(List.of(plain), List.of(ends(plain))), CAMERA[0], CAMERA[1], CAMERA[2]);
        assertEquals(DepthGpu.HalfStep.COMPOSITE, table.composite(true), "no light standing in, an empty table");
        table.frame(written(List.of(strip, plain), List.of(ends(strip), ends(plain))), CAMERA[0], CAMERA[1],
            CAMERA[2]);
        assertEquals(DepthGpu.HalfStep.OWN_SKIP_COMPOSITE, table.composite(true), "a light standing in, its blocks");
        assertEquals(DepthGpu.HalfStep.COMPOSITE, table.composite(false), "the play tests' switch off");
        table.none();
        assertEquals(DepthGpu.HalfStep.COMPOSITE, table.composite(true), "a frame the stand-in shader does not draw");
    }

    @Test
    void everyKeyIsFoundWithinTheMostProbesAndNoOther() {
        Random random = new Random(5);
        List<DrawnLight> lights = new ArrayList<>();
        List<double[]> ends = new ArrayList<>();
        for (int at = 0; at < LightBlocks.MAX_LIGHTS; at++) {
            double[] stretch = new double[6];
            for (int axis = 0; axis < 3; axis++) {
                stretch[axis] = CAMERA[axis] - 40 + 80 * random.nextDouble();
                stretch[axis + 3] = stretch[axis] + (random.nextBoolean() ? 0 : -3 + 6 * random.nextDouble());
            }
            lights.add(new HeldEndsTest.Strip(stretch, BlockCells.NONE, true));
            ends.add(stretch);
        }
        OwnBlocks table = new OwnBlocks();
        table.frame(written(lights, ends), CAMERA[0], CAMERA[1], CAMERA[2]);
        Map<Long, Integer> expected = new HashMap<>();
        ends.forEach(stretch -> listed(OwnBlocks.blocksOf(stretch, 0, 1)).forEach((block, kinds) ->
            expected.merge(block, kinds, (one, other) -> one | other)));
        int keys = 0;
        for (Map.Entry<Long, Integer> block : expected.entrySet()) {
            keys += Integer.bitCount(block.getValue());
            for (int kind = 1; kind <= OwnBlocks.BEHIND_SIDE + EAST; kind++) {
                boolean kept = (block.getValue() >> (kind - 1) & 1) != 0;
                assertEquals(kept, held(table, BlockCells.x(block.getKey()), BlockCells.y(block.getKey()),
                    BlockCells.z(block.getKey()), kind), "kind " + kind + " of " + block.getKey());
            }
        }
        assertTrue(table.slots() >= 4 * keys && Integer.bitCount(table.slots()) == 1, table.slots() + " for " + keys);
        assertTrue(table.mostProbes() < 16, table.mostProbes() + " probes at most");
        for (int at = 0; at < 100_000; at++) {
            int[] block = {CAMERA_BLOCK[0] - 60 + random.nextInt(120), CAMERA_BLOCK[1] - 60 + random.nextInt(120),
                CAMERA_BLOCK[2] - 60 + random.nextInt(120)};
            if (!expected.containsKey(BlockCells.of(block[0], block[1], block[2]))) {
                assertFalse(held(table, block[0], block[1], block[2], OwnBlocks.LIES_IN), "absent " + block[0] + " "
                    + block[1] + " " + block[2]);
            }
        }
    }

    @Test
    void aTableOfMoreKeysThanItHoldsKeepsThoseOfTheLightsWrittenFirstAndItsProbesShort() {
        List<DrawnLight> lights = new ArrayList<>();
        List<double[]> ends = new ArrayList<>();
        for (int at = 0; at < LightBlocks.MAX_LIGHTS; at++) {
            double y = CAMERA_BLOCK[1] - 8 + at / 16 + 0.5;
            double z = CAMERA_BLOCK[2] - 8 + at % 16 + 0.5;
            double[] stretch = {CAMERA_BLOCK[0] - LONG_RUN + 0.5, y, z, CAMERA_BLOCK[0] + LONG_RUN + 0.5, y, z};
            lights.add(new HeldEndsTest.Strip(stretch, BlockCells.NONE, true));
            ends.add(stretch);
        }
        OwnBlocks table = new OwnBlocks();
        table.frame(written(lights, ends), CAMERA[0], CAMERA[1], CAMERA[2]);
        assertTrue(table.mostProbes() < 16, table.mostProbes() + " probes at most for 256 runs of 501 blocks");
        int[] first = {CAMERA_BLOCK[0] + LONG_RUN, CAMERA_BLOCK[1] - 8, CAMERA_BLOCK[2] - 8};
        int[] last = {CAMERA_BLOCK[0] - LONG_RUN, CAMERA_BLOCK[1] + 7, CAMERA_BLOCK[2] + 7};
        assertTrue(held(table, first[0], first[1], first[2], OwnBlocks.LIES_IN), "the first light written is held");
        assertFalse(held(table, last[0], last[1], last[2], OwnBlocks.LIES_IN), "the last light written is dropped");
        assertFalse(held(table, CAMERA_BLOCK[0], CAMERA_BLOCK[1] + 20, CAMERA_BLOCK[2], OwnBlocks.LIES_IN),
            "a block no light lies in is absent");
    }

    @Test
    void aLongStretchLiesInEveryKeyedBlockHoweverFarItsEndsAndFollowsTheCamera() {
        double high = 70 + 1 / 32.0;
        DrawnLight run = new HeldEndsTest.Strip(new double[] {-1900, high, -40.5, 2100, high, -40.5}, BlockCells.NONE,
            true);
        OwnBlocks table = new OwnBlocks();
        table.frame(written(List.of(run), List.of(ends(run))), CAMERA[0], CAMERA[1], CAMERA[2]);
        assertTrue(held(table, 100, 70, -41, OwnBlocks.LIES_IN), "2000 blocks from its first end");
        assertTrue(held(table, 611, 70, -41, OwnBlocks.BEHIND_SIDE + DOWN), "511 blocks off");
        assertTrue(held(table, -412, 70, -41, OwnBlocks.LIES_IN), "512 blocks the other way");
        assertFalse(held(table, 612, 70, -41, OwnBlocks.LIES_IN), "512 blocks off, not keyed");
        table.frame(written(List.of(run), List.of(ends(run))), CAMERA[0] + 300, CAMERA[1], CAMERA[2]);
        assertTrue(table.holds(511, 0, 0, OwnBlocks.LIES_IN), "811 blocks along, the camera 300 on");
        assertTrue(table.holds(-512, 0, 0, OwnBlocks.LIES_IN), "the other way");
    }

    @Test
    void aLightComingIntoTheKeyedRangeIsKeyedThoughItsEndsStay() {
        DrawnLight high = new HeldEndsTest.Strip(new double[] {100.5, 370.5, -40.5, 100.5, 370.5, -40.5},
            BlockCells.NONE, true);
        OwnBlocks table = new OwnBlocks();
        table.frame(written(List.of(high), List.of(ends(high))), CAMERA[0], CAMERA[1], CAMERA[2]);
        assertFalse(held(table, 100, 370, -41, OwnBlocks.LIES_IN), "300 up, not keyed");
        table.frame(written(List.of(high), List.of(ends(high))), CAMERA[0], CAMERA[1] + 100, CAMERA[2]);
        assertTrue(table.holds(0, 200, 0, OwnBlocks.LIES_IN), "200 up once the camera has risen");
    }

    @Test
    void theTableIsHashedAsTheShaderHashesItAndWrittenAfterTheTilesRows() {
        Random random = new Random(9);
        for (int at = 0; at < 10_000; at++) {
            int key = OwnBlocks.key(random.nextInt(1024) - 512, random.nextInt(512) - 256, random.nextInt(1024) - 512,
                1 + random.nextInt(7));
            long mixed = key * 0x9E3779B1L & 0xFFFFFFFFL;
            assertEquals((mixed ^ mixed >>> 16) & (1 << 17) - 1, OwnBlocks.home(key, 1 << 17),
                "as uint arithmetic hashes " + key + " into the largest table");
        }
        DrawnLight strip = new HeldEndsTest.Strip(new double[] {100.5, 70.5, -40.5, 100.5, 70.5, -40.5},
            BlockCells.NONE, true);
        OwnBlocks table = new OwnBlocks();
        table.frame(written(List.of(strip), List.of(ends(strip))), CAMERA[0], CAMERA[1], CAMERA[2]);
        ByteBuffer frame = ByteBuffer.allocate(3 * Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        table.writeFrame(frame, TiledLights.HEIGHT);
        assertEquals(List.of(TiledLights.HEIGHT, TiledLights.WIDTH, 1), List.of(frame.getInt(0), frame.getInt(4),
            frame.getInt(8)), "the table's first row, its slots and the most probes a key takes");
        ByteBuffer texels = ByteBuffer.allocate(TiledLights.BYTES + table.slots() * Integer.BYTES)
            .order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(TiledLights.HEIGHT, new TiledLights().writeTexture(texels), "the tiles' rows first");
        assertEquals(1, table.writeTexture(texels), "then a row of the table");
        int key = OwnBlocks.key(0, 0, 0, OwnBlocks.LIES_IN);
        assertEquals(key, texels.getInt(TiledLights.BYTES + OwnBlocks.home(key, table.slots()) * Integer.BYTES),
            "a key at its slot, low byte first");
    }

    @Test
    void aBlockBeyondTheKeyedRangeIsNotHeld() {
        DrawnLight far = new HeldEndsTest.Strip(new double[] {612.5, 70.5, -40.5, 612.5, 70.5, -40.5},
            BlockCells.NONE, true);
        DrawnLight high = new HeldEndsTest.Strip(new double[] {100.5, 326.5, -40.5, 100.5, 326.5, -40.5},
            BlockCells.NONE, true);
        DrawnLight edge = new HeldEndsTest.Strip(new double[] {611.5, 325.5, -552.5, 611.5, 325.5, -552.5},
            BlockCells.NONE, true);
        OwnBlocks table = new OwnBlocks();
        OwnBlocks.Written lights = written(List.of(far, high, edge), List.of(ends(far), ends(high), ends(edge)));
        table.frame(lights, CAMERA[0], CAMERA[1], CAMERA[2]);
        assertFalse(held(table, 612, 70, -41, OwnBlocks.LIES_IN), "512 blocks across");
        assertFalse(held(table, 100, 326, -41, OwnBlocks.LIES_IN), "256 up");
        assertTrue(held(table, 611, 325, -553, OwnBlocks.LIES_IN), "511 across, 255 up and 512 the other way");
        table.frame(lights, CAMERA[0] + 1, CAMERA[1] + 1, CAMERA[2] + 1);
        assertTrue(table.holds(511, -1, -1, OwnBlocks.LIES_IN), "the far light came into range");
        assertTrue(table.holds(-1, 255, -1, OwnBlocks.LIES_IN), "the high light came into range");
        assertFalse(table.holds(511, 255, -512, OwnBlocks.LIES_IN), "the old edge key has gone");
    }

    /** Checks a column of blocks along z against the reference, taking each found from those listed; how many lie. */
    private static int checkColumn(double[] ends, int x, int y, Map<Long, Integer> listed) {
        int lying = 0;
        for (int z = -3; z <= 3; z++) {
            Boolean sure = within(ends, x, y, z);
            Integer kinds = listed.remove(BlockCells.of(x, y, z));
            if (sure != null) {
                assertEquals(sure, kinds != null, "block " + x + " " + y + " " + z + " of " + List.of(ends[0], ends[1],
                    ends[2], ends[3], ends[4], ends[5]));
                lying += sure ? 1 : 0;
            }
        }
        return lying;
    }

    /** The blocks of OwnBlocks.blocksOf by BlockCells, with their kinds' bits. */
    private static Map<Long, Integer> listed(int[] blocks) {
        Map<Long, Integer> listed = new HashMap<>();
        for (int at = 0; at < blocks.length; at += 4) {
            listed.put(BlockCells.of(blocks[at], blocks[at + 1], blocks[at + 2]), blocks[at + 3]);
        }
        return listed;
    }

    private static int kinds(double[] ends, int x, int y, int z) {
        return OwnBlocks.kinds(ends, 0, 1, new int[] {x, y, z});
    }

    /** The bits of those sides, as kinds' bits past the first. */
    private static int sides(int... sides) {
        int bits = 0;
        for (int side : sides) {
            bits |= 1 << side;
        }
        return bits;
    }

    /** Whether the table holds a block, given in world blocks, with a kind. */
    private static boolean held(OwnBlocks table, int x, int y, int z, int kind) {
        return table.holds(x - CAMERA_BLOCK[0], y - CAMERA_BLOCK[1], z - CAMERA_BLOCK[2], kind);
    }

    /** A frame's lights written, each with the ends it is drawn at; DepthLightsWritesTest's too. */
    static OwnBlocks.Written written(List<DrawnLight> lights, List<double[]> ends) {
        return drawnAt -> {
            for (int at = 0; at < lights.size(); at++) {
                drawnAt.accept(lights.get(at), ends.get(at));
            }
        };
    }

    private static double[] ends(DrawnLight light) {
        return new double[] {light.x1(), light.y1(), light.z1(), light.x2(), light.y2(), light.z2()};
    }

    /**
     * Whether a stretch passes at least a 64th inside a block, clipped slab by slab, a level axis wholly in or out;
     * null where it passes within SURE of the shrunk block either way.
     */
    private static Boolean within(double[] ends, int x, int y, int z) {
        boolean near = clips(ends, new int[] {x, y, z}, OwnBlocks.IN_BLOCK - SURE)
            != clips(ends, new int[] {x, y, z}, OwnBlocks.IN_BLOCK + SURE);
        return near ? null : clips(ends, new int[] {x, y, z}, OwnBlocks.IN_BLOCK);
    }

    private static boolean clips(double[] ends, int[] block, double in) {
        double enters = 0;
        double leaves = 1;
        for (int axis = 0; axis < 3; axis++) {
            double along = ends[axis + 3] - ends[axis];
            double low = block[axis] + in - ends[axis];
            double high = block[axis] + 1 - in - ends[axis];
            if (along == 0) {
                enters = low <= 0 && high >= 0 ? enters : 2;
            } else {
                enters = Math.max(enters, Math.min(low / along, high / along));
                leaves = Math.min(leaves, Math.max(low / along, high / along));
            }
        }
        return enters <= leaves;
    }
}

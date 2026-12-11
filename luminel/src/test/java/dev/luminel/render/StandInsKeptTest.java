package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.lights.BlockCells;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;
import org.junit.jupiter.api.Test;

/**
 * The game's light without the blocks lights stand in for, as the client keeps it: only blocks giving off light, the
 * nearest first up to the most, each cluster worked out once and again only once a change near it has rested; the
 * second texture taking each section the first grid uploads in the same frame, lowered, and handed over once every slot
 * is written; a light takes its blocks over gradually from the frame that texture holds their sections without them;
 * blocks beyond the grid or the most are out of range, their clusters kept a while with their light and take-over; a
 * cluster worked out again while a chunk lacks its light keeps the light it showed there; a block a light lies in lit
 * has the blocks looked at again at once, its light taken out only where the first texture holds it and shown once its
 * own section shows it, and one put out as the terrain shows it, by its state before until then, and the game's light
 * changing has both textures take it, as the terrain shows them (a frame later while no swap is seen), a run across a
 * section border in one frame; a cluster worked out before its own light spread is worked out again as it spreads; and
 * a lamp on a clock, its changes waiting past one another or its section building again for each, is stood in for
 * throughout, its light taken out of the second texture whenever its cluster is worked out again; and a light moved
 * onto a lamp lit is drawn where it was while the lamp's section has a build in hand, up to the longest wait, or for
 * two frames with none begun.
 */
class StandInsKeptTest {
    private static final long LAMP = BlockCells.of(8, 8, 8);
    private static final long FAR_LAMP = BlockCells.of(40, 8, 8);
    private static final long STONE = BlockCells.of(10, 8, 8);
    private static final long BESIDE_LAMP = BlockCells.of(7, 8, 8);
    private static final long FRAME_NANOS = 16_000_000L;
    /** The sky light every block of the tests' level has, and how far from the lamps' sections their light is read. */
    private static final int SKY = 15;
    private static final int LIT_SECTIONS = 3;
    /** Frames enough for the second texture to be written whole from a first grid read in one. */
    private static final int WHOLE = SectionWindow.SLOTS / GameLightGrid.UPLOADS_A_FRAME;
    /** How close two shares of a light's take-over must be to count as the same. */
    private static final float CLOSE = 1e-6F;
    /** Frames enough for a cluster worked out to rest, and so be worked out again as soon as a change asks. */
    private static final int RESTED = (int) (StandIns.REST_NANOS / FRAME_NANOS) + 2;
    /** How often a lamp on a clock is put out and lit again, every change waiting, all within the longest wait. */
    private static final int CLOCK_TOGGLES = 9;

    /** The blocks of the tests' level that give off light, each with its level; all else is air. */
    private final Map<Long, Integer> lamps = new HashMap<>(Map.of(LAMP, 12, FAR_LAMP, 12));
    /** The lamps lit whose light the engine has not spread yet, which it holds as dark. */
    private final Set<Long> unspread = new HashSet<>();
    private long now;
    private int version;
    private final List<Long> candidates = new ArrayList<>();
    /** Whether the tests' level has its chunks loaded, with their light, and from which x on it lacks them still. */
    private boolean loaded = true;
    private int unlitFrom = Integer.MAX_VALUE;
    /** The first grid, read whole each frame, and both textures as uploaded: each rectangle's place with its texels. */
    private final TerrainShown terrain = new TerrainShown();
    private final GameLightGrid first = new GameLightGrid(terrain);
    private final StandIns standIns = new StandIns(first);
    /** A strip lying in the block west of the lamp, standing in. */
    private final HeldEndsTest.Strip strip = new HeldEndsTest.Strip(new double[] {7, 8.04, 8.5, 8, 8.04, 8.5},
        new long[] {BESIDE_LAMP}, true);
    private final Map<List<Integer>, byte[]> firstTexture = new HashMap<>();
    private final Map<List<Integer>, byte[]> secondTexture = new HashMap<>();
    /** The places the first texture took this frame, and whether every one went to the second in that frame too. */
    private final List<List<Integer>> firstThisFrame = new ArrayList<>();
    private final List<List<Integer>> secondThisFrame = new ArrayList<>();
    private boolean mirroredAlike = true;
    /** Whether frames upload the textures, as a frame drawing lights does, and whether the first grid reads lamps. */
    private boolean uploading = true;
    private boolean readLamps = true;
    /** The time a frame's first grid may spend reading, by the tests' clock, which stands still within a frame. */
    private long readBudget = Long.MAX_VALUE / 2;
    /** The clock the stand-ins work clusters out by: the frames', or one a millisecond on at each look, to be slow. */
    private LongSupplier workClock = () -> now;
    private long workTime;

    private final StandIns.Level level = new StandIns.Level() {
        @Override
        public int stored(int x, int y, int z) {
            if (!loaded(x, z)) {
                return 0;
            }
            int most = 0;
            for (Map.Entry<Long, Integer> lamp : lamps.entrySet()) {
                long at = lamp.getKey();
                if (unspread.contains(at)) {
                    continue;
                }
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
            return loaded && x < unlitFrom;
        }
    };

    /** Draws frames from a camera beside the lamp, each with the candidates as they stand. */
    private void frames(int count) {
        framesFrom(count, 8.5);
    }

    /** Draws frames from a camera so far east, level with the lamp. */
    private void framesFrom(int count, double cameraX) {
        for (int frame = 0; frame < count; frame++) {
            now += FRAME_NANOS;
            terrain.frame(now);
            first.follow(cameraX, 8.5, 8.5);
            first.update(this::readLevel, readBudget, () -> now);
            standIns.frame(candidates, List.of(), version, level, cameraX, 8.5, 8.5, now, workClock);
            if (uploading) {
                upload();
            }
        }
    }

    /** Uploads both textures as a frame drawing lights does, noting whether the second took all the first did. */
    private void upload() {
        firstThisFrame.clear();
        secondThisFrame.clear();
        standIns.upload((x, y, wide, high, texels) -> keep(firstTexture, firstThisFrame, x, y, texels),
            (x, y, wide, high, texels) -> keep(secondTexture, secondThisFrame, x, y, texels));
        mirroredAlike &= secondThisFrame.containsAll(firstThisFrame);
    }

    private static void keep(Map<List<Integer>, byte[]> texture, List<List<Integer>> thisFrame, int x, int y,
        ByteBuffer texels) {
        byte[] bytes = new byte[texels.remaining()];
        texels.duplicate().get(bytes);
        texture.put(List.of(x, y), bytes);
        thisFrame.add(List.of(x, y));
    }

    /** The tests' level's light, as the first grid reads it: the lamps' near their sections, full sky light. */
    private void readLevel(int sectionX, int sectionY, int sectionZ, byte[] into) {
        boolean near = readLamps && Math.abs(sectionY) <= 1 && Math.abs(sectionZ) <= 1 && sectionX >= -1
            && sectionX <= LIT_SECTIONS;
        for (int block = 0; block < into.length; block++) {
            int x = (sectionX << 4) + (block & 15);
            int y = (sectionY << 4) + (block >> 8);
            int z = (sectionZ << 4) + (block >> 4 & 15);
            into[block] = GameLightGrid.packed(near ? level.stored(x, y, z) : 0, SKY);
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
        assertFalse(standIns.handed(first), "the second texture, not yet written whole");
        frames(WHOLE);
        assertTrue(standIns.handed(first), "written whole");
    }

    @Test
    void standInsFollowingAGridReplacedAreNotHandedOver() {
        candidates(LAMP);
        frames(WHOLE + 1);
        assertTrue(standIns.handed(first));
        assertFalse(standIns.handed(new GameLightGrid()), "a frame whose first texture holds another grid's sections");
    }

    @Test
    void withNoBlockStoodInForThereIsNoTextureToDrawWith() {
        candidates(STONE);
        frames(WHOLE + 1);
        assertFalse(standIns.handed(first));
        assertEquals(0, standIns.workedOut());
    }

    @Test
    void theSecondTextureTakesEachSectionTheFirstUploadsInTheSameFrameLowered() {
        candidates(LAMP);
        frames(WHOLE + 10);
        framesFrom(3, 300.5);
        frames(WHOLE + 10);
        assertTrue(mirroredAlike, "every section the first texture took, the second took in the same frame");
        for (Map.Entry<List<Integer>, byte[]> section : secondTexture.entrySet()) {
            byte[] whole = firstTexture.get(section.getKey());
            byte[] without = section.getValue();
            for (int block = 0; block < whole.length; block++) {
                assertEquals(GameLightGrid.skyLight(whole[block]), GameLightGrid.skyLight(without[block]));
                assertTrue(GameLightGrid.blockLight(without[block]) <= GameLightGrid.blockLight(whole[block]));
            }
        }
        int lamp = SectionSlots.inSection(8, 8, 8);
        byte[] lampsSection = secondTexture.get(List.of(GameLightGrid.textureX(0), GameLightGrid.textureY(0, 0)));
        assertEquals(12, GameLightGrid.blockLight(firstTexture.get(List.of(0, 0))[lamp]));
        assertEquals(0, GameLightGrid.blockLight(lampsSection[lamp]), "the lamp's own light gone without it");
    }

    @Test
    void aLightWaitsToTakeItsBlocksOverUntilTheSecondTextureHoldsThem() {
        frames(WHOLE);
        uploading = false;
        candidates(LAMP);
        frames(20);
        assertEquals(1, standIns.workedOut());
        assertEquals(0F, standIns.takenOver(new long[] {LAMP}), "worked out, but not uploaded");
        uploading = true;
        frames(1);
        assertEquals(0F, standIns.takenOver(new long[] {LAMP}), "held from this frame");
        frames(5);
        assertEquals(5F * FRAME_NANOS / StandIns.TAKE_OVER_NANOS, standIns.takenOver(new long[] {LAMP}), CLOSE);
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
        frames(WHOLE);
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
    void aLampsChunkArrivingWithItsLightHasItStoodInForFromTheNextFrame() {
        loaded = false;
        candidates(LAMP);
        frames(1);
        assertFalse(standIns.inRange(new long[] {LAMP}), "its chunk, or its light, not there yet");
        loaded = true;
        frames(1);
        assertEquals(1, standIns.standsInFor(new long[] {LAMP}), "looked at again at once, not once a rest is over");
    }

    @Test
    void aClusterOutOfRangeKeepsItsLightAndIsTakenOverAgainFromTheFrameItIsBack() {
        long[] lamp = {LAMP};
        frames(WHOLE);
        candidates(LAMP);
        frames(20);
        assertEquals(1F, standIns.takenOver(lamp));
        framesFrom(5, 300.5);
        assertEquals(0, standIns.standsInFor(lamp));
        assertEquals(0F, standIns.takenOver(lamp), "out of range");
        readBudget = 0;
        List<Float> back = new ArrayList<>();
        for (int frame = 0; frame < WHOLE; frame++) {
            frames(1);
            back.add(standIns.takenOver(lamp));
        }
        assertEquals(1, standIns.workedOut(), "its light kept, not worked out again");
        assertTrue(back.stream().allMatch(share -> share == 1F), "taken over as far as it was from the frame it is"
            + " back, while the first grid reads the sections round it again a section a frame: " + back);
    }

    @Test
    void aClusterOutOfRangeIsKeptHalfAMinute() {
        frames(WHOLE);
        candidates(LAMP);
        frames(20);
        framesFrom(1, 300.5);
        now += KeptWhileNeeded.NANOS;
        framesFrom(1, 300.5);
        frames(WHOLE);
        assertEquals(2, standIns.workedOut(), "worked out again, its light dropped half a minute after it went");
    }

    @Test
    void theClustersOutOfRangeKeptAreTheNearestUpToTheMost() {
        readLamps = false;
        List<Long> both = new ArrayList<>(patch(0, 20));
        both.addAll(patch(200, 10));
        candidates(both.toArray(Long[]::new));
        frames(WHOLE);
        framesFrom(WHOLE, 205.5);
        int worked = standIns.workedOut();
        assertEquals(2, worked);
        framesFrom(2, 1000.5);
        framesFrom(WHOLE, 205.5);
        assertEquals(worked, standIns.workedOut(), "the 100 lamps nearer the camera as both went, kept");
        frames(WHOLE);
        assertEquals(worked + 1, standIns.workedOut(), "the 200 farther, past the most in all, worked out again");
    }

    /** Lamps ten deep along z, so many long along x from there, each of level 12: their blocks. */
    private List<Long> patch(int fromX, int along) {
        List<Long> blocks = new ArrayList<>();
        for (int x = fromX; x < fromX + along; x++) {
            for (int z = 8; z < 18; z++) {
                blocks.add(BlockCells.of(x, 8, z));
                lamps.put(BlockCells.of(x, 8, z), 12);
            }
        }
        return blocks;
    }

    @Test
    void aClusterWorkedOutBeforeTheLightRoundItCameIsWorkedOutAgainAsItComes() {
        unlitFrom = 16;
        frames(WHOLE);
        candidates(LAMP);
        frames(5);
        assertEquals(1, standIns.workedOut(), "the chunk east of the lamp's still lacking its light");
        unlitFrom = Integer.MAX_VALUE;
        frames(1);
        assertEquals(2, standIns.workedOut(), "worked out again as that light came, not once a rest is over");
        frames(100);
        assertEquals(2, standIns.workedOut(), "and no more");
    }

    @Test
    void aBlockALightLiesInChangingHasTheBlocksLookedAtAgainLitAtOnceAndPutOutAsThePictureShowsIt() {
        long[] lamp = {LAMP};
        lamps.remove(LAMP);
        candidates(LAMP);
        frames(WHOLE);
        assertEquals(0, standIns.standsInFor(lamp), "a block giving off no light");
        relight(LAMP, 12);
        standIns.lightChanged(0, 0, 0);
        frames(1);
        assertEquals(1, standIns.standsInFor(lamp), "lit again: looked at again at once, not once a rest is over");
        frames(WHOLE);
        lamps.remove(LAMP);
        standIns.blockChanged(BlockCells.x(STONE), BlockCells.y(STONE), BlockCells.z(STONE), lamp(0), lamp(0));
        frames(2);
        assertEquals(1, standIns.standsInFor(lamp), "a block no light lies in changing: not looked at again");
        standIns.blockChanged(BlockCells.x(LAMP), BlockCells.y(LAMP), BlockCells.z(LAMP), lamp(12), lamp(0));
        frames(1);
        assertEquals(1, standIns.standsInFor(lamp), "put out: not in the frame its section is built again");
        frames(1);
        assertEquals(0, standIns.standsInFor(lamp), "put out: looked at again in the next");
    }

    @Test
    void aLampPutOutKeepsItsLightInTheFirstTextureAndOutOfTheSecondUntilThePictureShowsItOut() {
        long[] lamp = {LAMP};
        int inLamp = SectionSlots.inSection(8, 8, 8);
        List<Integer> lampsSection = List.of(GameLightGrid.textureX(0), GameLightGrid.textureY(0, 0));
        candidates(LAMP);
        frames(WHOLE + 1);
        relight(LAMP, 0);
        first.lightChanged(0, 0, 0);
        standIns.lightChanged(0, 0, 0);
        frames(1);
        assertEquals(1, standIns.standsInFor(lamp), "the frame the light engine puts it out, its section's picture not"
            + " built again yet");
        assertTrue(standIns.goingOut(lamp), "going out, the picture still showing its light");
        assertTrue(standIns.handed(first));
        assertEquals(12, GameLightGrid.blockLight(firstTexture.get(lampsSection)[inLamp]), "its light as the picture"
            + " still shows it");
        assertEquals(0, GameLightGrid.blockLight(secondTexture.get(lampsSection)[inLamp]), "taken out without it");
        frames(1);
        assertEquals(0, standIns.standsInFor(lamp), "the next frame, as the picture shows it out");
        assertFalse(standIns.goingOut(lamp), "gone, stood in for no more");
        assertEquals(0, GameLightGrid.blockLight(firstTexture.get(lampsSection)[inLamp]));
    }

    @Test
    void aLampLitIsStoodInForAtOnceItsLightTakenOutWhereTheFirstTextureHoldsIt() {
        long[] lamp = {LAMP};
        lamps.remove(LAMP);
        candidates(LAMP);
        terrain.listen(true);
        terrain.shown(9, 9, 9);
        frames(WHOLE + 1);
        relight(LAMP, 12);
        first.lightChanged(0, 0, 0);
        standIns.lightChanged(0, 0, 0);
        terrain.building(0, 0, 0);
        terrain.building(1, 0, 0);
        frames(1);
        assertEquals(1, standIns.standsInFor(lamp), "lit, its section's build in hand: stood in for at once");
        assertTrue(standIns.handed(first));
        assertEquals(0, firstTextureAt(LAMP), "its light not in the first texture until the picture shows it");
        assertEquals(0, textureAt(secondTexture, LAMP), "so none taken out of the second");
        terrain.shown(0, 0, 0);
        frames(1);
        assertEquals(12, firstTextureAt(LAMP), "its own section shown, the one beside it still building");
        assertEquals(0, textureAt(secondTexture, LAMP), "taken out as the first texture holds it");
    }

    @Test
    void aLampLitShowsItsLightOnceItsOwnSectionShowsItWhateverTheSectionsRoundIt() {
        lamps.remove(LAMP);
        candidates(LAMP);
        terrain.listen(true);
        terrain.shown(9, 9, 9);
        frames(WHOLE + 1);
        assertTrue(standIns.showsLightOf(LAMP), "unchanged");
        relight(LAMP, 12);
        terrain.building(0, 0, 0);
        terrain.building(1, 0, 0);
        frames(1);
        assertFalse(standIns.showsLightOf(LAMP), "lit, its section's build in hand");
        terrain.shown(0, 0, 0);
        frames(1);
        assertTrue(standIns.showsLightOf(LAMP), "its own section shown, the one beside it still building");
        standIns.blockChanged(BlockCells.x(LAMP), BlockCells.y(LAMP), BlockCells.z(LAMP), lamp(12), lamp(12));
        terrain.building(0, 0, 0);
        frames(1);
        assertTrue(standIns.showsLightOf(LAMP), "changed again, its light kept");
    }

    @Test
    void aLightMovedOntoALampLitWhoseBuildNeverSwapsInIsHeldUntilTheLongestWait() {
        HeldEnds held = movedOntoALampLit(true);
        int bound = (int) Math.ceil(TerrainShown.LONGEST_WAIT_NANOS / (double) FRAME_NANOS);
        for (int frame = 1; frame < bound; frame++) {
            frames(1);
            held.frame(List.of(strip), standIns::showsLightOf);
            assertTrue(held.holds(strip), "frame " + frame + ", its section's build still in hand");
        }
        frames(1);
        held.frame(List.of(strip), standIns::showsLightOf);
        assertFalse(held.holds(strip), "at the longest wait");
    }

    @Test
    void aLightMovedOntoALampLitWhoseSectionIsNeverBuiltIsHeldTwoFrames() {
        HeldEnds held = movedOntoALampLit(false);
        frames(1);
        held.frame(List.of(strip), standIns::showsLightOf);
        assertTrue(held.holds(strip), "the frame the lamp is lit, no build of its section begun");
        frames(1);
        held.frame(List.of(strip), standIns::showsLightOf);
        assertFalse(held.holds(strip), "two frames on, as for a section out of sight");
    }

    /**
     * Draws a strip west of the lamp for a frame, then lengthens it over the lamp lit in the same tick, the lamp's
     * section's build begun if {@code building} and never swapped in; answers what keeps the strip's ends.
     */
    private HeldEnds movedOntoALampLit(boolean building) {
        lamps.remove(LAMP);
        candidates(BESIDE_LAMP, LAMP);
        terrain.listen(true);
        terrain.shown(9, 9, 9);
        frames(WHOLE + 1);
        HeldEnds held = new HeldEnds();
        held.frame(List.of(strip), standIns::showsLightOf);
        relight(LAMP, 12);
        if (building) {
            terrain.building(0, 0, 0);
        }
        strip.set(new double[] {7, 8.04, 8.5, 9, 8.04, 8.5}, new long[] {BESIDE_LAMP, LAMP});
        return held;
    }

    @Test
    void aLampLitInTheTickItsLightIsPlacedIsStoodInForAtOnce() {
        long[] lamp = {LAMP};
        lamps.remove(LAMP);
        frames(WHOLE);
        relight(LAMP, 12);
        candidates(LAMP);
        frames(1);
        assertEquals(1, standIns.standsInFor(lamp), "looked at as the light came, lit");
    }

    @Test
    void aLampLitAndPutOutIsStoodInForWhileTheTerrainMayStillShowItLit() {
        long[] lamp = {LAMP};
        lamps.remove(LAMP);
        candidates(LAMP);
        terrain.listen(true);
        terrain.shown(9, 9, 9);
        frames(WHOLE);
        relight(LAMP, 12);
        terrain.building(0, 0, 0);
        candidates(LAMP);
        frames(1);
        assertEquals(1, standIns.standsInFor(lamp), "lit, its build in hand, stood in for at once");
        relight(LAMP, 0);
        terrain.shown(0, 0, 0);
        frames(1);
        assertEquals(1, standIns.standsInFor(lamp), "the build lit swapped in, put out since");
        terrain.building(0, 0, 0);
        terrain.shown(0, 0, 0);
        frames(1);
        assertEquals(0, standIns.standsInFor(lamp), "put out as shown");
    }

    @Test
    void aLampOnAClockWhoseChangesWaitPastOneAnotherIsStoodInForAndItsLightTakenOutWhereverTheFirstTextureHoldsIt() {
        long[] lamp = {LAMP};
        candidates(LAMP);
        terrain.listen(true);
        terrain.shown(9, 9, 9);
        frames(RESTED);
        assertEquals(1F, standIns.takenOver(lamp), CLOSE, "lit, stood in for and taken over");
        for (int toggle = 0; toggle < CLOCK_TOGGLES; toggle++) {
            boolean lit = toggle % 2 == 1;
            relight(LAMP, lit ? 12 : 0);
            first.lightChanged(0, 0, 0);
            standIns.lightChanged(0, 0, 0);
            terrain.building(0, 0, 0);
            if (toggle == CLOCK_TOGGLES / 2) {
                standIns.chunkArrived(1, 0);
            }
            frames(1);
            String at = "toggle " + toggle + (lit ? ", lit" : ", put out") + ", every change waiting";
            assertEquals(1, standIns.standsInFor(lamp), at + ": stood in for, as the picture may show it lit");
            assertEquals(12, firstTextureAt(LAMP), at + ": its light in the first texture as the last build shows it");
            assertEquals(0, textureAt(secondTexture, LAMP), at + ": taken out of the second, its cluster worked out"
                + " again or not");
            assertEquals(1F, standIns.takenOver(lamp), CLOSE, at + ": taken over whole throughout");
            assertEquals(!lit, standIns.goingOut(lamp), at + ": going out as its latest change puts it out");
        }
        terrain.shown(0, 0, 0);
        frames(1);
        assertEquals(0, standIns.standsInFor(lamp), "the clock stopped put out and shown: let go");
        assertEquals(0, firstTextureAt(LAMP), "its light gone from the first texture in the same frame");
        assertEquals(0, textureAt(secondTexture, LAMP));
    }

    @Test
    void aChangeRoundAClusterWhileItsLampAwaitsItsLightIsWorkedOutOnceTheLampHasIt() {
        long torch = BlockCells.of(18, 8, 8);
        long besideTorch = BlockCells.of(17, 8, 8);
        candidates(LAMP);
        terrain.listen(true);
        terrain.shown(9, 9, 9);
        frames(RESTED);
        int workedOut = standIns.workedOut();
        relight(LAMP, 6);
        first.lightChanged(0, 0, 0);
        terrain.building(0, 0, 0);
        lamps.put(torch, 10);
        first.lightChanged(1, 0, 0);
        standIns.chunkArrived(1, 0);
        frames(1);
        int whileAwaited = standIns.workedOut();
        terrain.shown(0, 0, 0);
        frames(RESTED);
        assertEquals(9, firstTextureAt(besideTorch), "the torch's light in the first texture");
        assertEquals(9, textureAt(secondTexture, besideTorch), "and in the second, the cluster worked out again with"
            + " the torch once the dimmed lamp showed: the torch is not stood in for");
        assertEquals(workedOut, whileAwaited, "not worked out while the lamp, dimmed, was stood in for as lit");
        assertEquals(workedOut + 1, standIns.workedOut(), "worked out once, after the lamp showed, as it rested");
    }

    @Test
    void aLampOnAClockFasterThanItsSectionBuildsIsStoodInForThroughoutItsLightTakenOutWhereverTheFirstTextureHoldsIt() {
        long[] lamp = {LAMP};
        candidates(LAMP);
        terrain.listen(true);
        terrain.shown(9, 9, 9);
        frames(RESTED);
        terrain.building(0, 0, 0);
        int workedOut = standIns.workedOut();
        for (int toggle = 0; toggle < 2 * RESTED + 2; toggle++) {
            boolean lit = toggle % 2 == 1;
            relight(LAMP, lit ? 12 : 0);
            first.lightChanged(0, 0, 0);
            standIns.lightChanged(0, 0, 0);
            terrain.shown(0, 0, 0);
            terrain.building(0, 0, 0);
            frames(1);
            String at = "toggle " + toggle + (lit ? ", lit" : ", put out") + ", the build before swapped in";
            assertEquals(1, standIns.standsInFor(lamp), at + ": stood in for throughout");
            if (toggle > 0) {
                assertEquals(lit ? 12 : 0, firstTextureAt(LAMP), at + ": the first texture taking each change as its"
                    + " build swaps in, read as the level stands then, never waiting the second a change may");
            }
            assertEquals(0, textureAt(secondTexture, LAMP), at + ": taken out of the second whatever the first holds,"
                + " its cluster worked out again as the light round it changes");
            assertEquals(1F, standIns.takenOver(lamp), CLOSE, at + ": taken over whole throughout");
        }
        assertTrue(standIns.workedOut() - workedOut <= 3, "worked out again once a rest as the light round it"
            + " changed, put out or not, " + (standIns.workedOut() - workedOut) + " times");
    }

    @Test
    void aRunAcrossASectionBorderPutOutIsLetGoInOneFrameOnceBothSectionsShowIt() {
        long west = BlockCells.of(15, 8, 8);
        long east = BlockCells.of(16, 8, 8);
        long[] run = {west, east};
        lamps.clear();
        lamps.put(west, 12);
        lamps.put(east, 12);
        candidates(west, east);
        terrain.listen(true);
        terrain.shown(9, 9, 9);
        frames(WHOLE + 1);
        assertEquals(2, standIns.standsInFor(run));
        relight(west, 0);
        relight(east, 0);
        for (int sectionX = 0; sectionX < 2; sectionX++) {
            first.lightChanged(sectionX, 0, 0);
            standIns.lightChanged(sectionX, 0, 0);
            terrain.building(sectionX, 0, 0);
        }
        frames(1);
        assertEquals(2, standIns.standsInFor(run), "both sections' builds in hand");
        assertTrue(standIns.goingOut(run), "both going out as the picture still shows them lit");
        terrain.shown(0, 0, 0);
        frames(1);
        assertEquals(2, standIns.standsInFor(run), "the west's swapped in, the east's beside it still in hand");
        assertEquals(0, firstTextureAt(west), "the west's light as its own faces show it");
        assertEquals(12, firstTextureAt(east), "the east's as its faces still show it");
        terrain.shown(1, 0, 0);
        frames(1);
        assertEquals(0, standIns.standsInFor(run), "both shown, let go in the one frame");
        assertEquals(0, firstTextureAt(west));
        assertEquals(0, firstTextureAt(east));
    }

    /** A block light's traits as the tests' level gives them, at that level. */
    private static int lamp(int lightLevel) {
        return LightWithout.traits(1, lightLevel, false);
    }

    /** Sets a lamp's level, 0 to put it out, telling the stand-ins of its block's change with its traits before. */
    private void relight(long block, int lightLevel) {
        int before = lamp(lamps.getOrDefault(block, 0));
        if (lightLevel == 0) {
            lamps.remove(block);
        } else {
            lamps.put(block, lightLevel);
        }
        standIns.blockChanged(BlockCells.x(block), BlockCells.y(block), BlockCells.z(block), before, lamp(lightLevel));
    }

    /** A block's block light as the first texture holds it. */
    private int firstTextureAt(long block) {
        return textureAt(firstTexture, block);
    }

    /** A block's block light as a texture holds it. */
    private static int textureAt(Map<List<Integer>, byte[]> texture, long block) {
        int x = BlockCells.x(block);
        int y = BlockCells.y(block);
        int z = BlockCells.z(block);
        byte[] section = texture.get(List.of(GameLightGrid.textureX(x >> SectionSlots.SECTION_SHIFT),
            GameLightGrid.textureY(y >> SectionSlots.SECTION_SHIFT, z >> SectionSlots.SECTION_SHIFT)));
        return GameLightGrid.blockLight(section[SectionSlots.inSection(x, y, z)]);
    }

    @Test
    void aClusterWorkedOutBeforeItsOwnLightSpreadIsWorkedOutAgainAsItSpreads() {
        unspread.add(LAMP);
        frames(WHOLE);
        candidates(LAMP);
        frames(5);
        assertEquals(1, standIns.workedOut(), "the lamp lit, its light not spread yet");
        unspread.clear();
        first.lightChanged(0, 0, 0);
        standIns.lightChanged(0, 0, 0);
        frames(1);
        assertEquals(1, standIns.workedOut(), "its light spread, not shown yet");
        frames(1);
        assertEquals(2, standIns.workedOut(), "worked out again as its light spread, not once a rest is over");
        standIns.lightChanged(0, 0, 0);
        frames(2);
        assertEquals(2, standIns.workedOut(), "its light spread, a change round it rests first");
        frames(WHOLE);
        int lamp = SectionSlots.inSection(8, 8, 8);
        List<Integer> lampsSection = List.of(GameLightGrid.textureX(0), GameLightGrid.textureY(0, 0));
        assertEquals(12, GameLightGrid.blockLight(firstTexture.get(lampsSection)[lamp]));
        assertEquals(0, GameLightGrid.blockLight(secondTexture.get(lampsSection)[lamp]), "the lamp's light gone"
            + " without it");
    }

    @Test
    void aClusterWorkedOutAgainWhileAColumnLacksItsLightKeepsTheLightItShowedThere() {
        candidates(LAMP);
        frames(WHOLE);
        unlitFrom = SectionSlots.SECTION_BLOCKS;
        first.chunkLeft(1, 0);
        standIns.lightChanged(0, 0, 0);
        frames((int) (StandIns.REST_NANOS / FRAME_NANOS) + 2);
        assertEquals(2, standIns.workedOut(), "worked out again as the game's light round it changed, the chunk east of"
            + " it gone");
        unlitFrom = Integer.MAX_VALUE;
        first.chunkArrived(1, 0);
        workClock = () -> workTime += StandIns.WORK_NANOS;
        frames(1);
        assertEquals(2, standIns.workedOut(), "being worked out again as that chunk's light comes");
        List<Integer> east = List.of(GameLightGrid.textureX(1), GameLightGrid.textureY(0, 0));
        int block = SectionSlots.inSection(16, 8, 8);
        assertEquals(4, GameLightGrid.blockLight(firstTexture.get(east)[block]), "the lamp's light there, come back");
        assertEquals(0, GameLightGrid.blockLight(secondTexture.get(east)[block]), "lowered from the frame it is shown"
            + " by the light worked out while that chunk was there");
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

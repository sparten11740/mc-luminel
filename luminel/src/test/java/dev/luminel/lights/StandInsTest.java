package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.HandleLightGroup;
import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.SegmentLight;
import dev.luminel.render.StandIns;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * The blocks placed lights stand in for: those a light lies in or touches, not one a stretch merely ends against; only
 * for a light told to, not a flash or one following a pose, and one in a ship's plot for its blocks there alone, aboard
 * (shown in the status); the count of changes still while the same blocks are stood in for; a light taken away keeping
 * its blocks until its fade ends; and a light whose blocks change twice in a second standing in for none until it has
 * rested, yet placed standing in all the while and as it fades; and a light standing in drawn at its share of its
 * blocks' light.
 */
class StandInsTest {
    private static final PointLight LAMP = PointLight.at(1.5, 2.5, 3.5).standsIn(true);

    private final LightRegistry registry = TestEngine.freshRegistry(new Ships() {
        @Override
        public boolean inPlotGrid(double x, double z) {
            return x > 1000;
        }

        @Override
        public Ship holding(double x, double z) {
            return null;
        }
    });
    private final HandleLightGroup group = LuminelApi.owner("standins").newHandleGroup();

    private Set<Long> blocks() {
        return Set.copyOf(registry.standInBlocks());
    }

    private static Set<Long> blocksOf(double... ends) {
        return Arrays.stream(StandInPlaces.blocksOf(ends)).boxed().collect(Collectors.toSet());
    }

    @Test
    void aPointStandsInForTheBlockThatHoldsItAndThoseItTouches() {
        assertEquals(Set.of(BlockCells.of(1, 2, 3)), blocksOf(1.5, 2.5, 3.5, 1.5, 2.5, 3.5));
        assertEquals(Set.of(BlockCells.of(-1, -61, -4), BlockCells.of(-1, -61, -3)),
            blocksOf(-0.5, -60.5, -3, -0.5, -60.5, -3), "a light on the face between two blocks, in either");
        assertEquals(Set.of(BlockCells.of(4, 0, 0)), blocksOf(4.1, 0.5, 0.5, 4.1, 0.5, 0.5), "a tenth off the face");
    }

    @Test
    void aLightOutsideThePackedRangeReleasesItsBlocksAndCanReturn() {
        LightHandle lamp = group.add(LAMP);
        lamp.set(LAMP.movedTo(1.5, 4098.5, 3.5));
        assertTrue(blocks().isEmpty(), "y 4098 must not wrap to y 2");
        Viewpoint eye = new Viewpoint(0, 4096, 0, 0F, 128, Sight.EVERYTHING);
        assertFalse(registry.frame(eye, 8, LightKind.all()).get(0).placedStandingIn(), "ordinary light only");
        lamp.set(LAMP);
        assertEquals(Set.of(BlockCells.of(1, 2, 3)), blocks());
    }

    @Test
    void aShipsLightCannotStandInForAnUnrelatedPlotBlock() {
        LightHandle lamp = group.add(LAMP.movedTo(2000.5, 2.5, 3.5));
        assertEquals(1, registry.standingInAboard());
        lamp.set(LAMP.movedTo(2000.5, 4098.5, 3.5));
        assertEquals(0, registry.standingInAboard());
        assertTrue(blocks().isEmpty());
    }

    @Test
    void thePackedRangeIncludesTheBlocksTouchedAfterTheEndsAreInset() {
        assertEquals(Set.of(BlockCells.of(0, 2047, 0)), blocksOf(0.5, 2047.5, 0.5, 0.5, 2048, 0.5));
        assertTrue(blocksOf(0.5, 2048, 0.5, 0.5, 2048, 0.5).isEmpty(), "a point touches the block above");
        assertTrue(blocksOf(0.5, 0.5, 0.5, 0.5, 2049, 0.5).isEmpty(), "the second end is outside");
        assertTrue(blocksOf(-33_554_432.5, 0, 0, -33_554_432.5, 0, 0).isEmpty());
        double last = Integer.MAX_VALUE + 0.5;
        assertTrue(blocksOf(0, 0, last, 0, 0, last).isEmpty(), "an inclusive int loop would wrap at the last z");
    }

    @Test
    void aStretchStandsInForTheBlocksItPassesThrough() {
        assertEquals(Set.of(BlockCells.of(0, 0, 0), BlockCells.of(1, 0, 0), BlockCells.of(2, 0, 0)),
            blocksOf(0.5, 0.5, 0.5, 2.5, 0.5, 0.5));
        assertEquals(Set.of(BlockCells.of(0, 0, 0), BlockCells.of(1, 0, 0), BlockCells.of(1, 1, 0),
            BlockCells.of(0, 1, 0)), blocksOf(0.5, 0.5, 0.5, 1.5, 1.5, 0.5), "through an edge, the four round it");
        assertEquals(StandInPlaces.MOST_STRETCH + 1, blocksOf(0.5, 0.5, 0.5, 5000.5, 0.5, 0.5).size(),
            "a stretch longer than is counted, only so far from its first end");
    }

    @Test
    void aStripEndingOnABlocksFaceStandsInForNoBlockPastItsEnd() {
        Set<Long> across = new HashSet<>();
        Set<Long> onFace = new HashSet<>();
        for (int x = 5; x < 10; x++) {
            across.add(BlockCells.of(x, 8, 8));
            onFace.add(BlockCells.of(x, 7, 8));
            onFace.add(BlockCells.of(x, 8, 8));
        }
        assertEquals(across, blocksOf(5, 8.5, 8.5, 10, 8.5, 8.5), "a strip across five whole blocks");
        assertEquals(onFace, blocksOf(5, 8, 8.5, 10, 8, 8.5), "lying on their faces, the blocks on both sides");
        assertEquals(Set.of(BlockCells.of(5, 8, 8)), blocksOf(5.01, 8.5, 8.5, 5.03, 8.5, 8.5),
            "a strip shorter than its ends' inset, where its middle lies");
    }

    @Test
    void onlyALightToldToStandsIn() {
        group.add(PointLight.at(1.5, 2.5, 3.5));
        assertTrue(blocks().isEmpty());
        assertEquals(0, registry.standInVersion());
        LightHandle lamp = group.add(LAMP);
        assertEquals(Set.of(BlockCells.of(1, 2, 3)), blocks());
        assertArrayEquals(new long[] {BlockCells.of(1, 2, 3)}, registry.standInBlocks(lamp));
        lamp.set(LAMP.standsIn(false));
        assertTrue(blocks().isEmpty());
        assertEquals(List.of(), registry.standInLights());
    }

    @Test
    void aLightStandingInIsDrawnAtItsShareOfItsBlocksLightAndOneNotStandingInWhole() {
        group.add(LAMP.intensity(0.8F).standInShare(0.25F));
        group.add(PointLight.at(5.5, 2.5, 3.5).standInShare(0.25F));
        List<? extends DrawnLight> drawn = TestEngine.frame(registry, 8, 0F);
        DrawnLight lamp = drawn.stream().filter(light -> light.x1() < 2).findFirst().orElseThrow();
        DrawnLight other = drawn.stream().filter(light -> light.x1() > 2).findFirst().orElseThrow();
        float part = 64F / DrawnLight.PART_STEPS;
        assertEquals(part, lamp.blockPart(), "a quarter, to a byte's step");
        assertEquals(0.8F * part, lamp.intensity(), 1e-6F, "its intensity times its share, as every backend draws it");
        assertEquals(1F, other.blockPart(), "a share counts only for a light told to stand in");
        assertEquals(1F, other.intensity());
    }

    @Test
    void aShareTooSmallForAByteStepIsDrawnAtOneStepAndAShareOf0AtNone() {
        LightHandle tiny = group.add(LAMP.standInShare(0.001F));
        assertEquals(1F / DrawnLight.PART_STEPS, TestEngine.frame(registry, 8, 0F).get(0).blockPart(),
            "never rounded down to no light at all");
        tiny.set(LAMP.standInShare(0F));
        registry.tick(true);
        assertEquals(0F, TestEngine.frame(registry, 8, 1F).get(0).blockPart(), "unless asked for none");
    }

    @Test
    void aFlashAPoseAndAShipsPlotStandInForNothing() {
        group.flash(LAMP, 5);
        assertTrue(blocks().isEmpty(), "a flash");
        group.add(LAMP.movedTo(2000.5, 2.5, 3.5));
        assertTrue(blocks().isEmpty(), "a light in a ship's plot");
        group.add(LAMP);
        group.follow((partialTick, pose) -> true);
        assertTrue(blocks().isEmpty(), "a light whose group follows a pose");
        assertEquals(2, registry.standInLights().size(), "the lights told to, standing in for nothing");
        group.follow(null);
        assertEquals(Set.of(BlockCells.of(1, 2, 3)), blocks(), "back in the level's own blocks");
    }

    @Test
    void aLightInAShipsPlotStandsInAboardForNoneOfTheWorldsBlocks() {
        LightHandle aboard = group.add(LAMP.movedTo(2000.5, 2.5, 3.5));
        assertTrue(blocks().isEmpty(), "none of the world's");
        assertArrayEquals(BlockCells.NONE, registry.standInBlocks(aboard));
        assertEquals(List.of(), registry.standInLights(), "not among those standing in for the world's blocks");
        assertEquals(1, registry.standingInAboard());
        group.add(LAMP);
        assertEquals("2 lights for 0 blocks, 1 out of range, 1 aboard", StandIns.summary(null,
            registry.standInLights(), registry.standInBoxes(), registry.standingInAboard()), "counted, then named");
        aboard.set(LAMP.movedTo(2000.5, 2.5, 3.5).standsIn(false));
        assertEquals(0, registry.standingInAboard(), "only while told to");
        aboard.set(LAMP.movedTo(2000.5, 2.5, 3.5));
        group.follow((partialTick, pose) -> true);
        assertEquals(0, registry.standingInAboard(), "nor in a group following a pose");
    }

    @Test
    void theCountOfChangesIsStillWhileTheBlocksAreTheSame() {
        LightGroup lamps = LuminelApi.owner("standins").newGroup();
        lamps.set(List.of(LAMP, LAMP.movedTo(5.5, 2.5, 3.5)));
        int version = registry.standInVersion();
        List<Light> changed = List.of(LAMP.color(0xFF0000).intensity(0.3F).reach(3), LAMP.movedTo(5.25, 2.75, 3.5));
        lamps.set(changed);
        registry.tick(true);
        TestEngine.frame(registry, 1, 0.5F);
        lamps.set(List.of(changed.get(0), changed.get(1), LAMP));
        assertEquals(version, registry.standInVersion(), "another color, a move within the block, a frame that draws"
            + " one of them, and another light in a block stood in for already");
        lamps.set(List.of(LAMP, LAMP.movedTo(5.5, 2.5, 3.5)));
        assertEquals(version, registry.standInVersion(), "a light taken away, another still in its block");
        lamps.set(List.of(LAMP));
        assertEquals(version, registry.standInVersion(), "a light taken away while drawn, its block kept as it fades");
        for (int tick = 0; tick < Selection.FADE_TICKS; tick++) {
            TestEngine.tickAndFrame(registry, 1);
        }
        assertEquals(Set.of(BlockCells.of(1, 2, 3)), blocks(), "the block no light is in any more is let go");
        assertEquals(version + 1, registry.standInVersion());
    }

    @Test
    void lightsTakenAwayLetTheirBlocksGo() {
        LightHandle lamp = group.add(LAMP);
        group.add(SegmentLight.between(0.5, 0.5, 0.5, 2.5, 0.5, 0.5).standsIn(true));
        assertEquals(4, blocks().size());
        lamp.remove();
        assertEquals(3, blocks().size());
        group.clear();
        assertTrue(blocks().isEmpty());
        group.add(LAMP);
        registry.leaveLevel();
        assertTrue(blocks().isEmpty());
    }

    @Test
    void aLightTakenAwayWhileDrawnKeepsItsBlocksUntilItsFadeEnds() {
        LightHandle lamp = group.add(LAMP);
        for (int tick = 0; tick <= Selection.FADE_TICKS; tick++) {
            TestEngine.tickAndFrame(registry, 8);
        }
        int version = registry.standInVersion();
        lamp.remove();
        for (int tick = 1; tick < Selection.FADE_TICKS; tick++) {
            DrawnLight fading = TestEngine.tickAndFrame(registry, 8).get(0);
            assertArrayEquals(new long[] {BlockCells.of(1, 2, 3)}, fading.standInBlocks(), "fading at tick " + tick);
            assertEquals(Set.of(BlockCells.of(1, 2, 3)), blocks());
            assertEquals(version, registry.standInVersion());
        }
        assertEquals(List.of(), TestEngine.tickAndFrame(registry, 8));
        assertTrue(blocks().isEmpty(), "let go in the frame its fade ends");
        assertEquals(version + 1, registry.standInVersion());
    }

    @Test
    void aLightTakenAwayAsTheLevelIsLeftLetsItsBlocksGoAtOnce() {
        group.add(LAMP);
        TestEngine.tickAndFrame(registry, 8);
        TestEngine.tickAndFrame(registry, 8);
        registry.leaveLevel();
        assertTrue(blocks().isEmpty());
    }

    @Test
    void aLightMovedTwiceInASecondStandsInForNothingUntilItRests() {
        LightHandle lamp = group.add(LAMP);
        lamp.set(LAMP.movedTo(5.5, 2.5, 3.5));
        assertEquals(Set.of(BlockCells.of(5, 2, 3)), blocks(), "moved once, it stands in where it is");
        registry.tick(true);
        lamp.set(LAMP.movedTo(6.5, 2.5, 3.5));
        assertTrue(blocks().isEmpty(), "moved again within the second");
        for (int tick = 1; tick < StandInPlaces.SETTLE_TICKS; tick++) {
            registry.tick(true);
            assertTrue(blocks().isEmpty(), "still resting at tick " + tick);
        }
        registry.tick(true);
        assertEquals(Set.of(BlockCells.of(6, 2, 3)), blocks(), "rested a second");
        for (int tick = 0; tick < StandInPlaces.SETTLE_TICKS; tick++) {
            registry.tick(true);
        }
        lamp.set(LAMP.movedTo(7.5, 2.5, 3.5));
        assertEquals(Set.of(BlockCells.of(7, 2, 3)), blocks(), "moved once more after its rest");
    }

    @Test
    void aLightPlacedStandingInStaysSoWhileItRestsAndFades() {
        group.add(PointLight.at(9.5, 2.5, 3.5));
        LightHandle lamp = group.add(LAMP);
        lamp.set(LAMP.movedTo(5.5, 2.5, 3.5));
        registry.tick(true);
        lamp.set(LAMP.movedTo(6.5, 2.5, 3.5));
        TestEngine.tickAndFrame(registry, 8);
        TestEngine.tickAndFrame(registry, 8);
        List<? extends DrawnLight> drawn = TestEngine.tickAndFrame(registry, 8);
        assertEquals(0, lightAt(drawn, 6.5).standInBlocks().length, "resting, it stands in for no block");
        assertTrue(lightAt(drawn, 6.5).placedStandingIn(), "yet was placed standing in");
        assertFalse(lightAt(drawn, 9.5).placedStandingIn(), "the light not told to was not");
        lamp.remove();
        DrawnLight fading = lightAt(TestEngine.tickAndFrame(registry, 8), 6.5);
        assertTrue(fading.fade() < 1 && fading.placedStandingIn(), "and stays so as it fades out");
    }

    private static DrawnLight lightAt(List<? extends DrawnLight> drawn, double x) {
        return drawn.stream().filter(light -> light.x1() == x).findFirst().orElseThrow();
    }
}

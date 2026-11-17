package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.SegmentLight;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * The blocks placed lights stand in for: those a light lies in or touches, not one a stretch merely ends against; only
 * for a light told to, not a flash, one following a pose or one in a ship's plot; the count of changes still while the
 * same blocks are stood in for; a light taken away keeping its blocks until its fade ends; and a light whose blocks
 * change twice in a second standing in for none until it has rested, yet placed standing in all the while and as it
 * fades.
 */
class StandInsTest {
    private static final PointLight LAMP = PointLight.at(1.5, 2.5, 3.5).standingIn(true);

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
    private final LightGroup group = LuminelApi.owner("standins").group();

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
        lamp.set(LAMP.standingIn(false));
        assertTrue(blocks().isEmpty());
        assertEquals(List.of(), registry.standInLights());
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
    void theCountOfChangesIsStillWhileTheBlocksAreTheSame() {
        group.set(List.of(LAMP, LAMP.movedTo(5.5, 2.5, 3.5)));
        int version = registry.standInVersion();
        group.set(List.of(LAMP.colour(0xFF0000).intensity(0.3F).reach(3), LAMP.movedTo(5.25, 2.75, 3.5)));
        registry.tick();
        TestEngine.frame(registry, 1, 0.5F);
        group.add(LAMP);
        assertEquals(version, registry.standInVersion(), "another colour, a move within the block, a frame that draws"
            + " one of them, and another light in a block stood in for already");
        group.set(List.of(LAMP, LAMP.movedTo(5.5, 2.5, 3.5)));
        assertEquals(version, registry.standInVersion(), "a light taken away, another still in its block");
        group.set(List.of(LAMP));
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
        group.add(SegmentLight.between(0.5, 0.5, 0.5, 2.5, 0.5, 0.5).standingIn(true));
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
        registry.tick();
        lamp.set(LAMP.movedTo(6.5, 2.5, 3.5));
        assertTrue(blocks().isEmpty(), "moved again within the second");
        for (int tick = 1; tick < StandInPlaces.SETTLE_TICKS; tick++) {
            registry.tick();
            assertTrue(blocks().isEmpty(), "still resting at tick " + tick);
        }
        registry.tick();
        assertEquals(Set.of(BlockCells.of(6, 2, 3)), blocks(), "rested a second");
        for (int tick = 0; tick < StandInPlaces.SETTLE_TICKS; tick++) {
            registry.tick();
        }
        lamp.set(LAMP.movedTo(7.5, 2.5, 3.5));
        assertEquals(Set.of(BlockCells.of(7, 2, 3)), blocks(), "moved once more after its rest");
    }

    @Test
    void aLightPlacedStandingInStaysSoWhileItRestsAndFades() {
        group.add(PointLight.at(9.5, 2.5, 3.5));
        LightHandle lamp = group.add(LAMP);
        lamp.set(LAMP.movedTo(5.5, 2.5, 3.5));
        registry.tick();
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

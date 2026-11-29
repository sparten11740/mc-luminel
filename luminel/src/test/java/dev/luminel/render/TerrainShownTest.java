package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.lights.BlockCells;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * When the terrain shows a change: a frame after it is noted while no swap has been seen; once one has, in the frame
 * its section's build begun after it is swapped in, whatever builds round it or begun since are in hand, or for a
 * change shown round its section every such build there, the game's order of building and drawing either way, at once
 * where none is in hand after the game has begun its builds, and at the latest once a build in hand has been waited for
 * a second; each change of a section by itself, a second waiting for its own build; builds handed from another thread
 * alike, and none taken while not listening.
 */
class TerrainShownTest {
    private static final long FRAME_NANOS = 16_000_000L;
    private static final long SECTION = BlockCells.of(0, 0, 0);

    private final TerrainShown terrain = new TerrainShown();
    private final TerrainShown.Changes changes = terrain.changes();
    private long now;

    /** A frame: the terrain takes its builds, then the changes it shows are taken, which it answers. */
    private List<Long> frame() {
        return frame(changes);
    }

    /** A frame as {@link #frame()}, answering the changes {@code taking} takes. */
    private List<Long> frame(TerrainShown.Changes taking) {
        now += FRAME_NANOS;
        terrain.frame(now);
        LongArrayList shown = new LongArrayList();
        taking.takeShown(shown::add);
        return shown;
    }

    /** Has the terrain see a swap, as it does once the game builds any section, and listen to the builds. */
    private void seen() {
        terrain.listen(true);
        terrain.shown(100, 0, 100);
        frame();
    }

    @Test
    void aChangeShowsAFrameAfterItIsNotedWhileNoSwapIsSeen() {
        terrain.listen(true);
        changes.note(0, 0, 0);
        terrain.building(0, 0, 0);
        assertTrue(changes.waits(0, 0, 0));
        assertEquals(List.of(), frame(), "the frame it is noted in");
        assertEquals(List.of(SECTION), frame(), "the next, a build in hand or not");
        assertFalse(changes.waits(0, 0, 0));
        assertEquals(List.of(), frame(), "taken once");
    }

    @Test
    void aChangeShowsInTheFrameItsSectionsBuildIsSwappedIn() {
        seen();
        changes.note(0, 0, 0);
        terrain.building(0, 0, 0);
        assertEquals(List.of(), frame(), "its build in hand");
        assertEquals(List.of(), frame(), "still in hand, a frame later");
        terrain.shown(0, 0, 0);
        assertEquals(List.of(SECTION), frame(), "swapped in");
    }

    @Test
    void aChangeBuiltAndSwappedInTheFrameItIsNotedShowsInThatFrame() {
        seen();
        changes.note(0, 0, 0);
        terrain.building(0, 0, 0);
        terrain.shown(0, 0, 0);
        assertEquals(List.of(SECTION), frame(), "built at once, as near the player under Fully Blocking");
    }

    @Test
    void aBuildInHandBesideTheSectionHoldsNoChangeOfItsLightBack() {
        seen();
        changes.note(0, 0, 0);
        terrain.building(0, 0, 0);
        terrain.shown(0, 0, 0);
        terrain.building(1, 0, 0);
        terrain.building(0, 1, 0);
        assertEquals(List.of(SECTION), frame(), "the player's section built at once under Semi Blocking, those"
            + " beside it whose light changed too on the workers");
    }

    @Test
    void aBuildInHandRoundTheSectionHoldsAChangeShownRoundItBackAndOneFurtherOffDoesNot() {
        TerrainShown.Changes around = terrain.changesAround();
        seen();
        around.note(0, 0, 0);
        terrain.building(0, 0, 0);
        terrain.building(1, -1, 1);
        terrain.building(2, 0, 0);
        terrain.shown(0, 0, 0);
        assertEquals(List.of(), frame(around), "a section diagonally beside it, which its block's light reaches");
        terrain.shown(1, -1, 1);
        assertEquals(List.of(SECTION), frame(around), "two sections off, which it does not");
    }

    @Test
    void aBuildBegunBeforeTheChangeHoldsNothingBack() {
        seen();
        terrain.building(0, 0, 0);
        changes.note(0, 0, 0);
        assertEquals(List.of(), frame(), "no build since it, the game yet to begin those for it");
        assertEquals(List.of(SECTION), frame(), "none begun since by the next frame");
    }

    @Test
    void aChangeNoBuildIsBegunForShowsOnceTheGameHasBegunItsBuilds() {
        seen();
        changes.note(0, 0, 0);
        terrain.building(5, 0, 5);
        assertEquals(List.of(SECTION), frame(), "others built after it, none of its own: out of sight");
    }

    @Test
    void aChangeBuiltAfterTheFrameIsDrawnShowsWhenThatBuildIsSwappedIn() {
        seen();
        changes.note(0, 0, 0);
        assertEquals(List.of(), frame(), "the frame drawn before the game begins its builds, as from 26.2");
        terrain.building(0, 0, 0);
        assertEquals(List.of(), frame(), "its build in hand");
        terrain.shown(0, 0, 0);
        assertEquals(List.of(SECTION), frame(), "swapped in after that frame was drawn, shown in this one");
    }

    @Test
    void aBuildInHandIsWaitedForASecondAtMost() {
        seen();
        changes.note(0, 0, 0);
        terrain.building(0, 0, 0);
        int frames = 1;
        while (frame().isEmpty()) {
            frames++;
        }
        assertEquals(TerrainShown.LONGEST_WAIT_NANOS / FRAME_NANOS + 1, frames, "a build never swapped in");
    }

    @Test
    void eachChangeOfASectionShowsByItself() {
        seen();
        changes.note(0, 0, 0);
        terrain.building(0, 0, 0);
        terrain.shown(0, 0, 0);
        changes.note(0, 0, 0);
        assertEquals(List.of(SECTION), frame(), "the first, its build swapped in, the second begun after it");
        assertTrue(changes.waits(0, 0, 0), "the second still waits");
        terrain.building(0, 0, 0);
        assertEquals(List.of(), frame(), "the second's build in hand");
        terrain.shown(0, 0, 0);
        assertEquals(List.of(SECTION), frame(), "the second's build swapped in");
        assertFalse(changes.waits(0, 0, 0));
    }

    @Test
    void aSecondChangeAfterTheFirstsBuildBeganWaitsForItsOwnBuildDrawnFirst() {
        seen();
        changes.note(0, 0, 0);
        assertEquals(List.of(), frame(), "drawn before the game begins its builds, as from 26.2");
        terrain.building(0, 0, 0);
        changes.note(0, 0, 0);
        assertEquals(List.of(), frame(), "the first's build in hand, the second noted after it began");
        terrain.building(0, 0, 0);
        assertEquals(List.of(), frame(), "a frame on, the second's build in hand");
        terrain.shown(0, 0, 0);
        assertEquals(List.of(SECTION), frame());
        assertFalse(changes.waits(0, 0, 0));
    }

    @Test
    void aChangeShowsOnceABuildBegunAfterItIsSwappedInThoughItsSectionIsBuildingAgain() {
        seen();
        changes.note(0, 0, 0);
        terrain.building(0, 0, 0);
        assertEquals(List.of(), frame(), "its build in hand");
        changes.note(0, 0, 0);
        terrain.shown(0, 0, 0);
        terrain.building(0, 0, 0);
        assertEquals(List.of(SECTION), frame(), "its build swapped in, the section building again for the next change,"
            + " as beside a clock faster than a build");
        assertTrue(changes.waits(0, 0, 0), "the next waits for its own build");
        terrain.shown(0, 0, 0);
        assertEquals(List.of(SECTION), frame());
        assertFalse(changes.waits(0, 0, 0));
    }

    @Test
    void aChangeShownRoundItsSectionShowsOnceEachSectionBuildingHasSwappedInABuildBegunAfterIt() {
        TerrainShown.Changes around = terrain.changesAround();
        seen();
        around.note(0, 0, 0);
        terrain.building(0, 0, 0);
        terrain.building(1, 0, 0);
        assertEquals(List.of(), frame(around), "both builds in hand");
        terrain.shown(0, 0, 0);
        terrain.shown(1, 0, 0);
        terrain.building(1, 0, 0);
        assertEquals(List.of(SECTION), frame(around), "both swapped in, the one beside building again");
    }

    @Test
    void buildsHandedFromAnotherThreadAreTakenAsTheFrameStarts() throws InterruptedException {
        seen();
        changes.note(0, 0, 0);
        terrain.building(0, 0, 0);
        Thread worker = new Thread(() -> terrain.shown(0, 0, 0));
        worker.start();
        worker.join();
        assertEquals(List.of(SECTION), frame(), "swapped in on a worker, as an empty section is");
    }

    @Test
    void noBuildIsTakenWhileNotListening() {
        seen();
        terrain.listen(false);
        changes.note(0, 0, 0);
        terrain.building(0, 0, 0);
        assertEquals(List.of(), frame(), "no build begun seen since the change");
        assertEquals(List.of(SECTION), frame(), "none in hand either");
    }

    @Test
    void buildsPastTheMostWaitingAreDroppedWithThoseInHand() {
        seen();
        changes.note(0, 0, 0);
        terrain.building(0, 0, 0);
        for (int build = 0; build < TerrainShown.MOST_WAITING; build++) {
            terrain.building(50, 0, 50);
        }
        assertEquals(List.of(SECTION), frame(), "its build forgotten, others begun since");
    }
}

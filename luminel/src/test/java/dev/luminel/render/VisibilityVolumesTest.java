package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.lights.DrawnLight;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/**
 * The lights' visibility volumes as a renderer keeps them: each light's entry, none without shadows or beyond their
 * reach, a light waiting unshown for its volume, work handed over no faster than the workers' hands take it, a volume
 * worked out again only as its light moves or a block in its box changes, the old one shown meanwhile, glass placed or
 * broken among them, and volumes forgotten in time, past the most, or as the level is left; a frame saying whether it
 * wrote a partial volume; and the lights round the camera keeping their planes of the mask, which says where each may
 * be shadowed.
 */
class VisibilityVolumesTest {
    /** The camera, in the middle of a block, so the camera's block is (100, 64, -200). */
    private static final Vec3 CAMERA = new Vec3(100.5, 64.5, -199.5);
    /** How many jobs the workers of the test of their hands may have in hand at once. */
    private static final int HANDS = 8;
    /** What an entry says of its light, as {@link #says} reads it. */
    private static final String NONE = "none";
    private static final String WAITING = "waiting";
    private static final String SHOWN = "shown";
    /** A vec4 of the entry, in bytes. */
    private static final int VEC4 = 16;
    /** The reach whose volume is the largest worked out, 65 cells across, and how many of those fill the texture. */
    private static final float LARGEST_REACH = 32;
    private static final int FILLING_THE_TEXTURE = 49;
    /** A bottom slab's boxes, in sixteenths. */
    private static final byte[] SLAB = {0, 0, 0, 16, 8, 16};
    /** A reach-8 volume's rectangle's width, its height and a partial one's height, in texels. */
    private static final int SMALL_WIDTH = 85;
    private static final int SMALL_HEIGHT = 68;
    private static final int SMALL_PARTIAL_HEIGHT = 136;
    /** A clock reading the tests move by hand, in nanoseconds. */
    private long now;
    /** The workers, which hold a job past a frame where a test says. */
    private final HeldJobs jobs = new HeldJobs();

    @Test
    void idleFramesReleaseTheLastVolumesWithoutAnotherDraw() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now);
        DrawnLight gone = new TestLight(100.5, 64.5, -199.5, 8, true);
        volumes.frame(grid(), List.of(gone), CAMERA);
        now += KeptWhileNeeded.NANOS;
        volumes.idle();
        assertEquals(SHOWN, says(entry(volumes, gone)));
        now++;
        volumes.idle();
        assertEquals(NONE, says(entry(volumes, gone)));
    }

    @Test
    void anEntrySaysWhereTheVolumeLiesFromTheCamerasBlockAndHowLargeItIs() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now);
        DrawnLight light = new TestLight(103.5, 66.5, -197.5, 8, true);
        volumes.frame(grid(), List.of(light), CAMERA);
        ByteBuffer entry = entry(volumes, light);
        assertEquals(SHOWN, says(entry));
        int volume = 2 * VEC4;
        int bias = VisibilityVolumes.ORIGIN_BIAS;
        assertEquals(103 - 8 - 100 + bias, entry.getInt(volume) & 1023, "the box's least x from the camera's block");
        assertEquals(66 - 8 - 64 + bias, entry.getInt(volume) >> 10 & 1023);
        assertEquals(-198 - 8 + 200 + bias, entry.getInt(volume) >> 20 & 1023);
        assertEquals(17, entry.getInt(volume + 4) & 255, "17 cells across for a reach of 8");
        assertEquals(17, entry.getInt(volume + 4) >> 8 & 255);
        assertEquals(17, entry.getInt(volume + 4) >> 16 & 255);
        assertEquals(5, entry.getInt(volume + 4) >>> 24, "five slices a row");
        assertEquals(0, entry.getInt(volume + 8), "the first rectangle in the texture's corner");
        float edge = 0.5F - VisibilityVolumes.NO_SHARE;
        assertEquals(103 - 8 - 100 + edge, entry.getFloat(0), 1e-4F, "open air clear out to the box's least cell");
        assertEquals(103 + 8 - 100 + 1 - edge, entry.getFloat(VEC4), 1e-4F, "and its most");
    }

    @Test
    void aClearBoxHoldsThePlacesReadOffTheFacesOfTheBlocksItLiesAgainst() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now);
        OcclusionGrid grid = grid();
        for (int x = 90; x <= 110; x++) {
            for (int z = -210; z <= -190; z++) {
                grid.set(x, 63, z, true);
                grid.set(x, 70, z, true);
            }
        }
        DrawnLight light = new TestLight(100.5, 64 + 1.0 / 32, -199.5, 6, true);
        volumes.frame(grid, List.of(light), CAMERA);
        ByteBuffer entry = entry(volumes, light);
        assertEquals(SHOWN, says(entry));
        float lift = 0.5F - 1F / 64;
        assertTrue(entry.getFloat(Float.BYTES) <= lift && entry.getFloat(VEC4 + Float.BYTES) >= 6 - lift,
            "the floor's top and the ceiling's underside, read that far off them, within it: "
                + entry.getFloat(Float.BYTES) + " to " + entry.getFloat(VEC4 + Float.BYTES));
        assertTrue(entry.getFloat(Float.BYTES) >= -0.25F && entry.getFloat(VEC4 + Float.BYTES) <= 6.25F,
            "and no deeper into those blocks than a quarter short of their middles");
    }

    @Test
    void aLightWithoutShadowsOrBeyondTheirReachHasNone() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now);
        DrawnLight through = new TestLight(101.5, 64.5, -199.5, 8, false);
        DrawnLight far = new TestLight(160.5, 64.5, -199.5, 8, true);
        volumes.frame(grid(), List.of(through, far), CAMERA);
        assertEquals(NONE, says(entry(volumes, through)));
        assertEquals(NONE, says(entry(volumes, far)), "60 blocks out, its reach ends past 48");
        assertFalse(volumes.waiting(through) || volumes.waiting(far), "neither held back");
        volumes.frame(null, List.of(through, far), CAMERA);
        assertEquals(NONE, says(entry(volumes, new TestLight(100.5, 64.5, -199.5, 8, true))),
            "a frame without the grid draws no shadows");
    }

    @Test
    void workStopsAtTheWorkersHandsAndALightWaitsUnshownUntilItsVolumeIsReady() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now, Workers.inline(HANDS));
        List<DrawnLight> lights = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            lights.add(new TestLight(90.5 + i % 8 * 3, 64.5, -205.5 + i / 8 * 3, 8, true));
        }
        OcclusionGrid grid = grid();
        volumes.frame(grid, lights, CAMERA);
        long shown = lights.stream().filter(light -> says(entry(volumes, light)).equals(SHOWN)).count();
        long waiting = lights.stream().filter(light -> says(entry(volumes, light)).equals(WAITING)).count();
        assertEquals(HANDS, shown, "as many shown as the workers' hands hold");
        assertEquals(lights.size(), shown + waiting, "the rest wait, unshown");
        for (DrawnLight light : lights) {
            assertEquals(says(entry(volumes, light)).equals(WAITING), volumes.waiting(light), "held back as it waits");
        }
        assertTrue(atWork(volumes) >= waiting, "every one waiting left to work on: " + volumes.report());
        for (int frame = 0; frame < lights.size(); frame++) {
            volumes.frame(grid, lights, CAMERA);
        }
        for (DrawnLight light : lights) {
            assertEquals(SHOWN, says(entry(volumes, light)), "every one shown in later frames");
            assertFalse(volumes.waiting(light));
        }
        assertEquals(0, atWork(volumes), "none left to work on");
        grid.set(103, 64, -199, true);
        volumes.frame(grid, lights, CAMERA);
        assertTrue(atWork(volumes) > 0, "a block changed in their boxes, those past the workers' hands left due");
    }

    @Test
    void aVolumeIsWorkedOutAgainOnlyAsItsLightMovesOrABlockInItsBoxChanges() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now);
        TestLight light = new TestLight(100.5, 70.5, -199.5, 8, true);
        OcclusionGrid grid = grid();
        List<Integer> uploads = new ArrayList<>();
        VisibilityVolumes.Upload counting = (x, y, width, height, texels) -> uploads.add(width * height);
        volumes.frame(grid, List.of(light), CAMERA);
        volumes.upload(counting);
        assertEquals(1, uploads.size(), "uploaded once it is done");
        light.x += VisibilityVolumes.MOVE_TOLERANCE / 2;
        volumes.frame(grid, List.of(light), CAMERA);
        volumes.upload(counting);
        assertEquals(1, uploads.size(), "moved within the tolerance, kept");
        light.x += VisibilityVolumes.MOVE_TOLERANCE * 2;
        volumes.frame(grid, List.of(light), CAMERA);
        volumes.upload(counting);
        assertEquals(2, uploads.size(), "moved past it, worked out again");
        grid.set(170, 64, -199, true);
        volumes.frame(grid, List.of(light), CAMERA);
        volumes.upload(counting);
        assertEquals(2, uploads.size(), "a block changing out of its box changes nothing");
        grid.set(110, 70, -199, true);
        volumes.frame(grid, List.of(light), CAMERA);
        volumes.upload(counting);
        assertEquals(2, uploads.size(), "nor does one in a section its box touches, past the box");
        grid.set(103, 70, -199, true);
        volumes.frame(grid, List.of(light), CAMERA);
        volumes.upload(counting);
        assertEquals(3, uploads.size(), "one in its box has it worked out again");
    }

    @Test
    void aVolumeWorkedOutAgainIsShownAsItWasUntilTheNextIsDone() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now, jobs.workers(HANDS));
        TestLight light = new TestLight(100.5, 70.5, -199.5, 8, true);
        OcclusionGrid grid = grid();
        List<Rectangle> uploads = new ArrayList<>();
        volumes.frame(grid, List.of(light), CAMERA);
        volumes.upload(keeping(uploads));
        int place = entry(volumes, light).getInt(2 * VEC4 + 8);
        light.x += VisibilityVolumes.MOVE_TOLERANCE * 2;
        jobs.holding = true;
        for (int frame = 0; frame < 3; frame++) {
            volumes.frame(grid, List.of(light), CAMERA);
            volumes.upload(keeping(uploads));
            assertEquals(SHOWN, says(entry(volumes, light)), "the old volume shown while the next is worked out");
            assertEquals(place, entry(volumes, light).getInt(2 * VEC4 + 8), "at its place");
        }
        assertEquals(1, uploads.size(), "nothing new uploaded meanwhile");
        assertEquals(1, jobs.waiting(), "one job in hand for the light, none more");
        jobs.letGo();
        volumes.frame(grid, List.of(light), CAMERA);
        volumes.upload(keeping(uploads));
        assertEquals(2, uploads.size(), "the next shown once done");
        assertEquals(place, uploads.get(1).place(), "in the place of the old, as large");
    }

    @Test
    void aLightNotDrawnOfLateGivesUpItsWorkAndHasItsVolumeWorkedOutAgainOnceDrawn() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now, jobs.workers(HANDS));
        TestLight light = new TestLight(100.5, 70.5, -199.5, 8, true);
        OcclusionGrid grid = grid();
        List<Rectangle> uploads = new ArrayList<>();
        volumes.frame(grid, List.of(light), CAMERA);
        volumes.upload(keeping(uploads));
        light.x += VisibilityVolumes.MOVE_TOLERANCE * 2;
        jobs.holding = true;
        volumes.frame(grid, List.of(light), CAMERA);
        volumes.upload(keeping(uploads));
        assertEquals(1, uploads.size(), "moved, its volume handed over but not done");
        now += VisibilityVolumes.SPARE_KEPT_NANOS + 1;
        volumes.frame(grid, List.of(), CAMERA);
        jobs.letGo();
        volumes.frame(grid, List.of(light), CAMERA);
        volumes.upload(keeping(uploads));
        assertEquals(2, uploads.size(), "drawn again, its work given up dropped, worked out afresh and shown");
        assertEquals(2, volumes.made(), "the work given up not counted made");
    }

    @Test
    void aLightBackFromGivingUpItsWorkKeepsItsPlaneUnmarkedUntilItsVolumeIsWorkedOutAgain() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now, jobs.workers(HANDS));
        TestLight light = new TestLight(103.5, 66.5, -197.5, 8, true);
        OcclusionGrid grid = grid();
        grid.set(103, 64, -198, true);
        int[] planes = {0, 0};
        volumes.frame(grid, List.of(light), CAMERA);
        volumes.order(List.of(light), planes, 1);
        now += VisibilityVolumes.RESTED_NANOS;
        volumes.frame(grid, List.of(light), CAMERA);
        volumes.order(List.of(light), planes, 1);
        assertEquals(0, volumes.maskAt(100, 64, -200) >> planes[0] & 1, "marked: no shadow in the open");
        light.x += VisibilityVolumes.MOVE_TOLERANCE * 2;
        jobs.holding = true;
        volumes.frame(grid, List.of(light), CAMERA);
        now += VisibilityVolumes.SPARE_KEPT_NANOS + 1;
        volumes.frame(grid, List.of(), CAMERA);
        volumes.order(List.of(), planes, 0);
        jobs.letGo();
        jobs.holding = true;
        TestLight newcomer = new TestLight(98.5, 66.5, -197.5, 8, true);
        volumes.frame(grid, List.of(newcomer, light), CAMERA);
        int[] round = {0, 1};
        volumes.order(List.of(newcomer, light), round, 2);
        int plane = round[0] == 1 ? 0 : 1;
        assertEquals(1, round[plane], "the light holds a plane");
        assertEquals(1, volumes.maskAt(100, 64, -200) >> plane & 1,
            "back, its work given up and handed over again, its plane not marked from the old volume meanwhile");
        jobs.letGo();
    }

    @Test
    void aChangeOutsideAVolumesBoxIsLookedAtOnceAndNotAgain() {
        OcclusionGrid grid = grid();
        VisibilityVolume volume = new VisibilityVolume();
        assertTrue(volume.fit(new TestLight(100.5, 70.5, -199.5, 8, true)));
        volume.begin(grid, false);
        assertTrue(volume.advance(Long.MAX_VALUE, () -> now));
        assertFalse(volume.mayBeStale(grid), "worked out from the grid as it is");
        grid.set(130, 70, -199, true);
        assertTrue(volume.mayBeStale(grid), "the grid changed, in a section its box does not touch");
        assertFalse(volume.stale(grid), "but not in its box");
        assertFalse(volume.mayBeStale(grid), "and that change is not looked at again");
        grid.set(103, 70, -199, true);
        assertTrue(volume.stale(grid), "one in its box is");
    }

    @Test
    void glassInTheBoxColorsTheVolumeAndItsLightStaysShownWhileItIsWorkedOutAgain() {
        TestLight light = new TestLight(100.5, 70.5, -199.5, 8, true);
        OcclusionGrid grid = grid();
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now, jobs.workers(HANDS));
        volumes.frame(grid, List.of(light), CAMERA);
        assertEquals(0, entry(volumes, light).getInt(2 * VEC4) & VisibilityVolumes.COLORED, "no glass, no color");
        assertEquals(0, volumes.entryBits() & LightBlocks.VOLUMES_COLORED, "the frame's bit says none colored");
        grid.setTint(103, 70, -199, 0xFFD05050);
        jobs.holding = true;
        volumes.frame(grid, List.of(light), CAMERA);
        assertFalse(volumes.waiting(light), "the glass placed, the old volume shown while the new is worked out");
        assertEquals(SHOWN, says(entry(volumes, light)));
        jobs.letGo();
        for (int frame = 0; frame < 20; frame++) {
            volumes.frame(grid, List.of(light), CAMERA);
            assertFalse(volumes.waiting(light), "frame " + frame);
        }
        assertEquals(VisibilityVolumes.COLORED, entry(volumes, light).getInt(2 * VEC4) & VisibilityVolumes.COLORED,
            "the glass's volume, colored");
        assertEquals(LightBlocks.VOLUMES_COLORED, volumes.entryBits() & LightBlocks.VOLUMES_COLORED,
            "and the frame's bit says so");
        assertTrue(volumes.report().contains(", 1 colored,"), volumes.report());
        grid.setTint(103, 70, -199, GlassTints.NONE);
        for (int frame = 0; frame < 20; frame++) {
            volumes.frame(grid, List.of(light), CAMERA);
            assertFalse(volumes.waiting(light), "the glass broken, frame " + frame);
        }
        assertEquals(0, entry(volumes, light).getInt(2 * VEC4) & VisibilityVolumes.COLORED, "no glass again");
        assertEquals(0, volumes.entryBits() & LightBlocks.VOLUMES_COLORED, "nor the frame's bit");
        assertTrue(volumes.report().contains(", 0 colored,"), volumes.report());
    }

    @Test
    void aVolumeShownWhileItsNextIsWrittenGoesUpWholeAsTheTextureIsMadeAgain() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now, jobs.workers(HANDS));
        TestLight light = new TestLight(100.5, 70.5, -199.5, 8, true);
        OcclusionGrid grid = grid();
        List<Rectangle> uploads = new ArrayList<>();
        volumes.frame(grid, List.of(light), CAMERA);
        volumes.upload(keeping(uploads));
        byte[] first = uploads.get(0).texels();
        grid.setShape(103, 70, -199, grid.shapes().nameOf(SLAB));
        jobs.holding = true;
        for (int frame = 0; frame < 4; frame++) {
            volumes.frame(grid, List.of(light), CAMERA);
            volumes.uploadAllAgain();
            volumes.upload(keeping(uploads));
        }
        assertEquals(SMALL_HEIGHT, uploads.get(uploads.size() - 1).height(), "the old volume shown meanwhile");
        jobs.letGo();
        volumes.frame(grid, List.of(light), CAMERA);
        volumes.upload(keeping(uploads));
        assertEquals(SMALL_PARTIAL_HEIGHT, uploads.get(uploads.size() - 1).height(), "the slab's volume shown at last");
        assertEquals(0, mismatches(uploads, first), "each upload of the old volume its texels as first uploaded");
    }

    @Test
    void aVolumeShownWhileItsNextIsWrittenGoesUpWholeAsTheVolumesArePackedAgain() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now, jobs.workers(HANDS));
        TestLight small = new TestLight(100.5, 70.5, -199.5, 8, true);
        TestLight filling = new TestLight(50.5, 64.5, -199.5, LARGEST_REACH, true);
        TestLight late = new TestLight(50.5, 64.5, -190.5, LARGEST_REACH, true);
        OcclusionGrid grid = grid();
        List<Rectangle> uploads = new ArrayList<>();
        volumes.frame(grid, List.of(small, filling), CAMERA);
        volumes.upload(keeping(uploads));
        byte[] first = uploads.stream().filter(r -> r.width() == SMALL_WIDTH).findFirst().orElseThrow().texels();
        grid.setShape(103, 70, -199, grid.shapes().nameOf(SLAB));
        jobs.holding = true;
        volumes.frame(grid, List.of(small, filling), CAMERA);
        volumes.upload(keeping(uploads));
        int already = uploads.size();
        jobs.holding = false;
        for (int frame = 0; frame < 5; frame++) {
            volumes.frame(grid, List.of(small, filling, late), CAMERA);
            volumes.upload(keeping(uploads));
        }
        long packedMidWork = uploads.subList(already, uploads.size()).stream()
            .filter(r -> r.width() == SMALL_WIDTH && r.height() == SMALL_HEIGHT).count();
        assertTrue(packedMidWork > 0, "the old volume uploaded again, packed again while its next was made");
        assertEquals(0, mismatches(uploads, first), "each upload of the old volume its texels as first uploaded");
        jobs.letGo();
        volumes.frame(grid, List.of(small, filling, late), CAMERA);
        volumes.upload(keeping(uploads));
        assertTrue(uploads.stream().anyMatch(r -> r.height() == SMALL_PARTIAL_HEIGHT), "the slab's volume shown");
    }

    @Test
    void aFrameSaysWhetherItWroteAPartialVolumeSoThePassReadsIt() {
        TestLight light = new TestLight(100.5, 70.5, -199.5, 8, true);
        OcclusionGrid grid = grid();
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now);
        for (int frame = 0; frame < 20 && !SHOWN.equals(says(entry(volumes, light))); frame++) {
            volumes.frame(grid, List.of(light), CAMERA);
        }
        assertFalse(volumes.partialWritten(), "no block filled in part, none written");
        grid.setShape(103, 70, -199, grid.shapes().nameOf(new byte[] {0, 0, 0, 16, 8, 16}));
        for (int frame = 0; frame < 20; frame++) {
            volumes.frame(grid, List.of(light), CAMERA);
        }
        assertFalse(volumes.partialWritten(), "a frame writing no entry yet");
        entry(volumes, light);
        assertTrue(volumes.partialWritten(), "a slab in the box, its volume written");
        assertEquals(DepthGpu.VolumeRead.PARTIAL, volumes.read(), "read as partial, no cell keeping side shares");
        volumes.frame(grid, List.of(light), CAMERA);
        assertFalse(volumes.partialWritten(), "a new frame, nothing written yet");
        assertEquals(DepthGpu.VolumeRead.PLAIN, volumes.read());
        grid.setShape(103, 70, -199, grid.shapes().nameOf(new byte[] {0, 0, 0, 16, 2, 16, 4, 2, 4, 12, 14, 12}));
        for (int frame = 0; frame < 20; frame++) {
            volumes.frame(grid, List.of(light), CAMERA);
        }
        entry(volumes, light);
        assertTrue(volumes.wrappingWritten(), "a lectern in the box, its volume written keeps side shares");
        assertEquals(DepthGpu.VolumeRead.WRAPPING, volumes.read(), "read by the shader reading side shares");
    }

    @Test
    void aVolumeIsKeptAsTheGridReadsItsBlocksAgainAndFindsThemAsTheyWere() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now);
        DrawnLight light = new TestLight(100.5, 70.5, -199.5, 8, true);
        OcclusionGrid.Sections floor = VisibilityVolumesTest::readFloor;
        OcclusionGrid grid = new OcclusionGrid(new BlockShapes());
        grid.follow(CAMERA.x, CAMERA.y, CAMERA.z);
        grid.update(floor, Long.MAX_VALUE / 2, () -> now);
        List<Integer> uploads = new ArrayList<>();
        VisibilityVolumes.Upload counting = (x, y, width, height, texels) -> uploads.add(width * height);
        volumes.frame(grid, List.of(light), CAMERA);
        volumes.upload(counting);
        grid.follow(CAMERA.x + 400, CAMERA.y, CAMERA.z);
        grid.follow(CAMERA.x, CAMERA.y, CAMERA.z);
        grid.update(floor, Long.MAX_VALUE / 2, () -> now);
        volumes.frame(grid, List.of(light), CAMERA);
        volumes.upload(counting);
        assertEquals(1, uploads.size(), "the camera went away and came back to the same blocks");
    }

    @Test
    void aLightNoLongerDrawnIsForgottenInTimeAndItsPlaceGivenBack() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now);
        DrawnLight gone = new TestLight(100.5, 64.5, -199.5, 8, true);
        OcclusionGrid grid = grid();
        volumes.frame(grid, List.of(gone), CAMERA);
        assertEquals(SHOWN, says(entry(volumes, gone)));
        now += KeptWhileNeeded.NANOS;
        volumes.frame(grid, List.of(), CAMERA);
        assertEquals(SHOWN, says(entry(volumes, gone)), "kept for a while");
        now++;
        volumes.frame(grid, List.of(), CAMERA);
        assertEquals(NONE, says(entry(volumes, gone)), "forgotten");
        DrawnLight next = new TestLight(110.5, 64.5, -199.5, 8, true);
        volumes.frame(grid, List.of(next), CAMERA);
        assertEquals(0, entry(volumes, next).getInt(2 * VEC4 + 8), "the forgotten light's place taken again");
    }

    @Test
    void aLightDrawnAgainShowsTheVolumeItHad() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now);
        DrawnLight back = new TestLight(100.5, 64.5, -199.5, 8, true);
        OcclusionGrid grid = grid();
        List<Integer> uploads = new ArrayList<>();
        volumes.frame(grid, List.of(back), CAMERA);
        volumes.upload((x, y, width, height, texels) -> uploads.add(width * height));
        for (int frame = 0; frame < 1000; frame++) {
            volumes.frame(grid, List.of(), CAMERA);
        }
        volumes.frame(grid, List.of(back), CAMERA);
        volumes.upload((x, y, width, height, texels) -> uploads.add(width * height));
        assertEquals(SHOWN, says(entry(volumes, back)));
        assertEquals(1, uploads.size(), "not worked out again, however many frames went by");
    }

    @Test
    void theLongestUnseenAreForgottenBeyondTheMostKept() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now);
        OcclusionGrid grid = grid();
        List<DrawnLight> lights = new ArrayList<>();
        for (int i = 0; i <= VisibilityVolumes.MOST_UNSEEN; i++) {
            DrawnLight light = new TestLight(100.5, 64.5, -199.5, 1, true);
            lights.add(light);
            volumes.frame(grid, List.of(light), CAMERA);
        }
        volumes.frame(grid, List.of(), CAMERA);
        assertEquals(NONE, says(entry(volumes, lights.get(0))), "the first drawn, unseen the longest, forgotten");
        assertEquals(SHOWN, says(entry(volumes, lights.get(1))), "the others kept");
    }

    @Test
    void aVolumeLeftWithoutRoomIsShownOnceThereIsRoom() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now);
        OcclusionGrid grid = grid();
        List<DrawnLight> lights = new ArrayList<>();
        for (int i = 0; i < FILLING_THE_TEXTURE + 1; i++) {
            lights.add(new TestLight(100.5 + i % 7, 64.5, -199.5 + i / 7, LARGEST_REACH, true));
        }
        volumes.frame(grid, lights, CAMERA);
        List<DrawnLight> unshown = lights.stream().filter(light -> says(entry(volumes, light)).equals(NONE)).toList();
        assertEquals(1, unshown.size(), "the largest texture holds all but one, which shines without shadows");
        assertEquals(unshown, lights.stream().filter(volumes::lacksRoom).toList(), "and is told apart");
        List<DrawnLight> drawn = new ArrayList<>(lights);
        drawn.remove(unshown.get(0) == lights.get(0) ? 1 : 0);
        volumes.frame(grid, drawn, CAMERA);
        assertEquals(SHOWN, says(entry(volumes, unshown.get(0))), "shown once a light no longer drawn leaves room");
    }

    @Test
    void leavingTheLevelForgetsEveryVolume() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now);
        DrawnLight light = new TestLight(100.5, 64.5, -199.5, 8, true);
        OcclusionGrid grid = grid();
        volumes.frame(grid, List.of(light), CAMERA);
        volumes.clear();
        assertEquals(NONE, says(entry(volumes, light)), "forgotten with the grid it was read from");
        assertTrue(volumes.report().contains(", 0 held"), volumes.report());
    }

    @Test
    void lightsRoundTheCameraKeepTheirPlanesAndTheMaskSaysWhereEachMayBeShadowed() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now);
        DrawnLight through = new TestLight(101.5, 64.5, -199.5, 8, false);
        DrawnLight first = new TestLight(103.5, 66.5, -197.5, 8, true);
        DrawnLight second = new TestLight(98.5, 66.5, -197.5, 8, true);
        OcclusionGrid grid = grid();
        grid.set(103, 64, -198, true);
        List<DrawnLight> lights = List.of(through, first, second);
        volumes.frame(grid, lights, CAMERA);
        int[] round = {0, 1, 2};
        volumes.order(lights, round, 3);
        assertEquals("[0, 1, 2]", Arrays.toString(round), "each takes a plane in the order first seen");
        assertEquals(-1 << 1, volumes.maskAt(100, 64, -200), "at first only the light without shadows is known");
        now += VisibilityVolumes.RESTED_NANOS;
        volumes.frame(grid, lights, CAMERA);
        volumes.order(lights, round, 3);
        assertEquals(-1 << 3, volumes.maskAt(100, 64, -200), "once rested, none of the three is shadowed in the open");
        assertEquals(-1 << 3 | 1 << 1, volumes.maskAt(103, 60, -198), "under the block only the light over it is");
        List<DrawnLight> fewer = List.of(second, first);
        volumes.frame(grid, fewer, CAMERA);
        int[] two = {0, 1};
        volumes.order(fewer, two, 2);
        assertEquals("[0, 1]", Arrays.toString(two), "the last plane's light takes the place of one gone");
        assertEquals(-1 << 2 | 1 << 1, volumes.maskAt(103, 60, -198), "its plane marked again there, the other kept");
        volumes.frame(null, fewer, CAMERA);
        volumes.order(fewer, two, 2);
        assertEquals(-1, volumes.maskAt(100, 64, -200), "no mask for a frame without shadows");
    }

    /** A rectangle as uploaded: its place in the texture ({@code x | y << 16}), its size in texels and its bytes. */
    private record Rectangle(int place, int width, int height, byte[] texels) {
    }

    /** An upload keeping each rectangle it is handed. */
    private static VisibilityVolumes.Upload keeping(List<Rectangle> uploads) {
        return (x, y, width, height, texels) -> uploads.add(rectangle(x | y << 16, width, height, texels));
    }

    private static Rectangle rectangle(int place, int width, int height, ByteBuffer texels) {
        byte[] bytes = new byte[texels.remaining()];
        texels.duplicate().get(bytes);
        return new Rectangle(place, width, height, bytes);
    }

    /** How many uploads of a reach-8 volume's old, plain rectangle differ from its texels as first uploaded. */
    private static long mismatches(List<Rectangle> uploads, byte[] first) {
        return uploads.stream().filter(r -> r.width() == SMALL_WIDTH && r.height() == SMALL_HEIGHT)
            .filter(r -> !Arrays.equals(r.texels(), first)).count();
    }

    /** How many volumes the last frame left to work on, as the report says. */
    private static int atWork(VisibilityVolumes volumes) {
        Matcher found = Pattern.compile("(\\d+) at work").matcher(volumes.report());
        assertTrue(found.find(), volumes.report());
        return Integer.parseInt(found.group(1));
    }

    /** A light's entry in the shadows' block. */
    private static ByteBuffer entry(VisibilityVolumes volumes, DrawnLight light) {
        ByteBuffer block = ByteBuffer.allocateDirect(VisibilityVolumes.ENTRY_BYTES).order(ByteOrder.nativeOrder());
        volumes.write(block, light);
        return block;
    }

    /** What an entry says of its light: no shadows (a clear box holding every place), waiting, or shown. */
    private static String says(ByteBuffer entry) {
        if (entry.getFloat(0) <= -VisibilityVolumes.EVERYWHERE) {
            return NONE;
        }
        return entry.getFloat(3 * Float.BYTES) > 0.5F ? WAITING : SHOWN;
    }

    /** A grid round the camera, every section read, holding no block that stops light. */
    private OcclusionGrid grid() {
        OcclusionGrid grid = new OcclusionGrid(new BlockShapes());
        grid.follow(CAMERA.x, CAMERA.y, CAMERA.z);
        grid.update((x, y, z, bits, tints, shapes) -> false, Long.MAX_VALUE / 2, () -> now);
        return grid;
    }

    /** A level whose sections at section y 4 have their first block stop light. */
    private static boolean readFloor(int sectionX, int sectionY, int sectionZ, long[] bits, int[] tints, byte[] names) {
        bits[0] = sectionY == 4 ? 1L : 0L;
        return false;
    }

    /** A point light as a backend is handed it, which a test may move. */
    private static final class TestLight implements DrawnLight {
        double x;
        final double y;
        final double z;
        final float reach;
        final boolean shadows;

        TestLight(double x, double y, double z, float reach, boolean shadows) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.reach = reach;
            this.shadows = shadows;
        }

        @Override
        public double x1() {
            return x;
        }

        @Override
        public double y1() {
            return y;
        }

        @Override
        public double z1() {
            return z;
        }

        @Override
        public double x2() {
            return x;
        }

        @Override
        public double y2() {
            return y;
        }

        @Override
        public double z2() {
            return z;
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
        public float reach() {
            return reach;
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
            return shadows;
        }
    }
}

package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.lights.DrawnLight;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/**
 * The visibility volumes and the mask's planes worked out on workers: the same, texel for texel, as worked out at once;
 * a light going on or turning faster than the work shown its volumes late, none given up, and none made anew once it
 * stands, but its first only where that sees it, so none shines through a wall; work for a light that came back to the
 * volume shown, or went, dropped, uncounted; no more jobs in hand than the workers take; a light placed just as another
 * takes a copy of its volume, but works its own out once a block in its box changed, and the volume it copies is worked
 * into by none meanwhile; a light taking over another's place takes its volume and plane over at once; the mask marked
 * in a copy that takes its place, emptied where the window moved meanwhile, a mask job left unfinished as the volumes
 * are cleared dropped before another marks the same copy; and the copy of the grid a job reads kept as it was copied.
 */
class VolumeWorkersTest {
    /** The camera, in the middle of a block, so the camera's block is (100, 64, -200). */
    private static final Vec3 CAMERA = new Vec3(100.5, 64.5, -199.5);
    /** A bottom slab's boxes, in sixteenths. */
    private static final byte[] SLAB = {0, 0, 0, 16, 8, 16};
    /** Red stained glass's tint. */
    private static final int RED_GLASS = GlassTints.tint(new float[] {0.6F, 0.2F, 0.2F, 0.46F, 0F});
    /** The most frames the threads' test waits for its volumes, each a millisecond apart. */
    private static final int MOST_FRAMES = 5000;
    /** Where a light's entry holds its box's place and its rectangle's, in bytes. */
    private static final int BOX = 32;
    private static final int PLACE = 40;

    private long now;
    private final HeldJobs jobs = new HeldJobs();

    @Test
    void volumesWorkedOutByThreadsAreTheSameTexelForTexelAsWorkedOutAtOnce() throws InterruptedException {
        List<DrawnLight> lights = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            lights.add(Lamp.point(92.5 + i % 6 * 3, 65.5 + i % 3, -206.5 + i / 6 * 4, 6 + i % 4 * 2));
        }
        lights.add(Lamp.strip(99, 64.03, -197.5, 103, 64.03, -197.5, 8, 0, 1, 0));
        Map<DrawnLight, byte[]> atOnce = settled(new VisibilityVolumes(() -> now), lights);
        VisibilityVolumes threaded = new VisibilityVolumes(() -> now, Workers.shared());
        Map<DrawnLight, byte[]> onThreads = settled(threaded, lights);
        assertTrue(Workers.shared().threads() >= 1, "on threads");
        for (DrawnLight light : lights) {
            assertArrayEquals(atOnce.get(light), onThreads.get(light), "light at " + light.x1() + ", " + light.z1());
        }
    }

    @Test
    void aLightGoingOnFasterThanTheWorkIsShownItsVolumesLate() {
        goesOnShownItsVolumesLate(1);
        goesOnShownItsVolumesLate(2);
        goesOnShownItsVolumesLate(3);
    }

    /** Has a light go on by a fifth of a block a frame, each volume taking so many frames, then stand. */
    private void goesOnShownItsVolumesLate(int framesAJob) {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now, jobs.workers(Integer.MAX_VALUE));
        OcclusionGrid grid = grid();
        Lamp borne = Lamp.point(90.5, 70.5, -199.5, 8);
        jobs.holding = false;
        volumes.frame(grid, List.of(borne), CAMERA);
        for (int frame = 1; frame <= 60; frame++) {
            borne.shift = frame * 0.2;
            jobs.holding = true;
            volumes.frame(grid, List.of(borne), CAMERA);
            if (frame % framesAJob == 0) {
                jobs.letGo();
            }
        }
        jobs.holding = true;
        volumes.frame(grid, List.of(borne), CAMERA);
        assertEquals(1 + 60 / framesAJob, volumes.made(), "a volume for each job, none given up");
        assertEquals(boxAt(102.5), boxOf(volumes, borne), 1, "shown where it was as the last was begun");
        jobs.letGo();
        volumes.frame(grid, List.of(borne), CAMERA);
        volumes.frame(grid, List.of(borne), CAMERA);
        assertEquals(boxAt(102.5), boxOf(volumes, borne), "once it stands, where it is");
        long made = volumes.made();
        for (int frame = 0; frame < 5; frame++) {
            volumes.frame(grid, List.of(borne), CAMERA);
        }
        assertEquals(made, volumes.made(), "and none anew as it stands");
    }

    @Test
    void aTurningLightIsShownItsVolumesLate() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now, jobs.workers(Integer.MAX_VALUE));
        OcclusionGrid grid = grid();
        Lamp turning = Lamp.strip(100.5, 70.5, -199.5, 100.5, 71.5, -199.5, 8, 1, 0, 0);
        volumes.frame(grid, List.of(turning), CAMERA);
        for (int frame = 1; frame <= 10; frame++) {
            turning.face(Math.toRadians(80 * frame));
            jobs.holding = true;
            volumes.frame(grid, List.of(turning), CAMERA);
            jobs.letGo();
        }
        volumes.frame(grid, List.of(turning), CAMERA);
        assertEquals(11, volumes.made(), "80 degrees on by each frame's end");
    }

    @Test
    void aLightsFirstVolumeIsShownElsewhereOnlyWhereItSeesTheLight() {
        assertFalse(shownFirstVolumeAt(50.5, 150.5), "moved 100 blocks on");
        assertFalse(shownFirstVolumeAt(100.5, 103.5), "moved behind the wall");
        assertTrue(shownFirstVolumeAt(100.5, 97.5), "moved as far in the open");
    }

    /**
     * Whether a light placed at one x and moved to another before its first volume, beside a wall at 102, is done shows
     * that there; in any case it shows its own next.
     */
    private boolean shownFirstVolumeAt(double from, double to) {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now, jobs.workers(Integer.MAX_VALUE));
        OcclusionGrid grid = walledGrid();
        Lamp light = Lamp.point(from, 70.5, -199.5, 8);
        jobs.holding = true;
        volumes.frame(grid, List.of(light), CAMERA);
        light.shift = to - from;
        volumes.frame(grid, List.of(light), CAMERA);
        jobs.letGo();
        jobs.holding = true;
        volumes.frame(grid, List.of(light), CAMERA);
        boolean shown = !volumes.waiting(light);
        assertEquals(shown ? 1 : 0, volumes.made());
        jobs.letGo();
        volumes.frame(grid, List.of(light), CAMERA);
        assertFalse(volumes.waiting(light));
        assertEquals(boxAt(to), boxOf(volumes, light), "its own");
        return shown;
    }

    @Test
    void aLightOfAnotherReachBehindAWallKeepsItsVolumeUntilItsOwnIsDone() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now, jobs.workers(Integer.MAX_VALUE));
        OcclusionGrid grid = walledGrid();
        Lamp light = Lamp.point(96.5, 70.5, -199.5, 8);
        volumes.frame(grid, List.of(light), CAMERA);
        light.reach = 9;
        light.shift = 4;
        jobs.holding = true;
        volumes.frame(grid, List.of(light), CAMERA);
        light.shift = 7;
        volumes.frame(grid, List.of(light), CAMERA);
        jobs.letGo();
        jobs.holding = true;
        volumes.frame(grid, List.of(light), CAMERA);
        assertEquals(1, volumes.made(), "the first of its new reach dropped, as it does not see it");
        assertEquals(boxAt(96.5), boxOf(volumes, light));
        jobs.letGo();
        volumes.frame(grid, List.of(light), CAMERA);
        assertEquals(boxAt(103.5) - 1, boxOf(volumes, light), "its own, a block larger");
    }

    /** The grid of {@link #grid} with a wall at x 102, larger than the lights' reach. */
    private OcclusionGrid walledGrid() {
        OcclusionGrid grid = grid();
        for (int at = 0; at < 24 * 24; at++) {
            grid.set(102, 58 + at / 24, -211 + at % 24, true);
        }
        return grid;
    }

    @Test
    void workForALightThatCameBackOrWentIsDroppedAndNotCounted() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now, jobs.workers(Integer.MAX_VALUE));
        OcclusionGrid grid = grid();
        Lamp moving = Lamp.point(100.5, 70.5, -199.5, 8);
        volumes.frame(grid, List.of(moving), CAMERA);
        moving.shift = 3;
        jobs.holding = true;
        volumes.frame(grid, List.of(moving), CAMERA);
        moving.shift = 1;
        volumes.frame(grid, List.of(moving), CAMERA);
        jobs.letGo();
        volumes.frame(grid, List.of(moving), CAMERA);
        assertEquals(2, volumes.made(), "the work for where it was given up, the volume shown nearer; that for where it"
            + " is done");
        assertEquals(boxAt(101.5), boxOf(volumes, moving));
        jobs.holding = true;
        Lamp gone = Lamp.point(95.5, 70.5, -199.5, 8);
        volumes.frame(grid, List.of(moving, gone), CAMERA);
        volumes.frame(grid(), List.of(), CAMERA);
        jobs.letGo();
        volumes.frame(grid, List.of(), CAMERA);
        assertEquals(2, volumes.made(), "the work for a light gone with its grid dropped");
    }

    /** What the box of a light of reach 8 at that x begins at, as its entry says. */
    private static int boxAt(double x) {
        return (int) Math.floor(x) - 8 - 100;
    }

    /** What the box of the volume a light shows begins at along x, from the camera's block. */
    private static int boxOf(VisibilityVolumes volumes, DrawnLight light) {
        return (entry(volumes, light).getInt(BOX) & 1023) - VisibilityVolumes.ORIGIN_BIAS;
    }

    @Test
    void noMoreJobsAreInHandThanTheWorkersTake() {
        int hands = 4;
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now, jobs.workers(hands));
        OcclusionGrid grid = grid();
        List<DrawnLight> lights = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            lights.add(Lamp.point(90.5 + i % 5 * 4, 66.5, -205.5 + i / 5 * 4, 6));
        }
        jobs.holding = true;
        volumes.frame(grid, lights, CAMERA);
        assertEquals(hands, jobs.waiting(), "as many handed over as the workers take");
        volumes.frame(grid, lights, CAMERA);
        assertEquals(hands, jobs.waiting(), "none more while those are in hand");
        assertTrue(volumes.report().contains("20 at work"), volumes.report());
        jobs.letGo();
        jobs.holding = true;
        volumes.frame(grid, lights, CAMERA);
        assertEquals(hands, volumes.made(), "those done taken back");
        assertEquals(hands, jobs.waiting(), "and as many more handed over");
        assertEquals(1, Workers.threadsFor(4), "a worker on four cores");
        assertEquals(2, Workers.threadsFor(10), "two on ten");
        assertEquals(Workers.MOST_THREADS, Workers.threadsFor(64), "at most three");
        assertEquals(1, Workers.threadsFor(1), "at least one");
    }

    @Test
    void aLightPlacedWhereAnotherIsTakesACopyOfItsVolume() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now, jobs.workers(Integer.MAX_VALUE));
        OcclusionGrid grid = grid();
        grid.set(102, 68, -199, true);
        Lamp first = Lamp.point(100.5, 70.5, -199.5, 8);
        Map<Integer, byte[]> uploads = new HashMap<>();
        volumes.frame(grid, List.of(first), CAMERA);
        volumes.upload(keeping(uploads));
        Lamp again = Lamp.point(100.5, 70.5, -199.5, 8);
        volumes.frame(grid, List.of(first, again), CAMERA);
        volumes.upload(keeping(uploads));
        assertEquals(1, volumes.made(), "one worked out");
        assertEquals(1, volumes.reused(), "the light placed again where the first is takes a copy");
        assertFalse(volumes.waiting(again), "shown in the frame it came");
        int firstPlace = entry(volumes, first).getInt(PLACE);
        int againPlace = entry(volumes, again).getInt(PLACE);
        assertTrue(firstPlace != againPlace, "each its own rectangle");
        assertArrayEquals(uploads.get(firstPlace), uploads.get(againPlace), "holding the same texels");
        Lamp later = Lamp.point(100.5, 70.5, -199.5, 8);
        volumes.frame(grid, List.of(later), CAMERA);
        assertEquals(2, volumes.reused(), "one placed again once the others are no longer drawn, as a blink");
    }

    @Test
    void aLightPlacedWhereAnotherWasWorksItsOwnOutOnceABlockInItsBoxChanged() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now, jobs.workers(Integer.MAX_VALUE));
        OcclusionGrid grid = grid();
        Lamp first = Lamp.point(100.5, 70.5, -199.5, 8);
        volumes.frame(grid, List.of(first), CAMERA);
        grid.set(102, 68, -199, true);
        Lamp again = Lamp.point(100.5, 70.5, -199.5, 8);
        Map<Integer, byte[]> uploads = new HashMap<>();
        volumes.frame(grid, List.of(again), CAMERA);
        volumes.upload(keeping(uploads));
        assertEquals(0, volumes.reused(), "no copy of a volume a block in whose box changed since");
        assertEquals(2, volumes.made(), "its own worked out");
        VisibilityVolumes fresh = new VisibilityVolumes(() -> now);
        Map<Integer, byte[]> freshUploads = new HashMap<>();
        fresh.frame(grid, List.of(again), CAMERA);
        fresh.upload(keeping(freshUploads));
        assertArrayEquals(freshUploads.get(entry(fresh, again).getInt(PLACE)),
            uploads.get(entry(volumes, again).getInt(PLACE)), "as worked out afresh with the block");
    }

    @Test
    void aVolumeACopyStillReadsIsNotWorkedIntoUntilTheCopyIsTakenBack() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now, jobs.workers(Integer.MAX_VALUE));
        OcclusionGrid grid = grid();
        Lamp first = Lamp.point(100.5, 70.5, -199.5, 8);
        Map<Integer, byte[]> uploads = new HashMap<>();
        volumes.frame(grid, List.of(first), CAMERA);
        volumes.upload(keeping(uploads));
        byte[] asWorkedOut = uploads.get(entry(volumes, first).getInt(PLACE));
        Lamp again = Lamp.point(100.5, 70.5, -199.5, 8);
        List<DrawnLight> both = List.of(first, again);
        jobs.holding = true;
        volumes.frame(grid, both, CAMERA);
        jobs.holding = false;
        grid.set(102, 68, -199, true);
        volumes.frame(grid, both, CAMERA);
        grid.set(98, 72, -199, true);
        volumes.frame(grid, both, CAMERA);
        jobs.letGo();
        jobs.holding = true;
        volumes.frame(grid, both, CAMERA);
        volumes.upload(keeping(uploads));
        assertEquals(1, volumes.reused(), "the light placed again took a copy");
        assertArrayEquals(asWorkedOut, uploads.get(entry(volumes, again).getInt(PLACE)),
            "of the first's volume as it was handed over, which the first, worked out twice since, did not work into");
        jobs.letGo();
    }

    @Test
    void aLightTakingOverAnothersPlaceTakesItsVolumeAndPlaneOverAtOnce() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now, jobs.workers(Integer.MAX_VALUE));
        OcclusionGrid grid = grid();
        grid.set(103, 61, -198, true);
        Lamp first = Lamp.point(103.5, 63.5, -197.5, 8);
        int[] round = {0};
        volumes.frame(grid, List.of(first), CAMERA);
        volumes.order(List.of(first), round, 1);
        now += VisibilityVolumes.RESTED_NANOS;
        volumes.frame(grid, List.of(first), CAMERA);
        volumes.order(List.of(first), round, 1);
        int place = entry(volumes, first).getInt(PLACE);
        jobs.holding = true;
        Lamp again = Lamp.point(103.5, 63.5, -197.5, 8);
        again.tookOver = first;
        volumes.frame(grid, List.of(again), CAMERA);
        volumes.order(List.of(again), round, 1);
        assertFalse(volumes.waiting(again), "shown in the frame it came");
        assertEquals(0, jobs.waiting(), "with nothing to work out, copy or mark");
        assertEquals(place, entry(volumes, again).getInt(PLACE), "the first's volume, where it was");
        ByteBuffer mask = ByteBuffer.allocate(4 * Integer.BYTES).order(ByteOrder.nativeOrder());
        volumes.writeMask(mask);
        assertEquals(1, mask.getInt(3 * Integer.BYTES), "its plane holding good as marked for the first");
        assertEquals(1, volumes.made());
        assertEquals(0, volumes.reused());
    }

    @Test
    void theMaskIsMarkedInACopyThatTakesItsPlaceAndEmptiedWhereTheWindowMovedMeanwhile() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now, jobs.workers(Integer.MAX_VALUE));
        OcclusionGrid grid = grid();
        grid.set(103, 61, -198, true);
        List<DrawnLight> lights = List.of(Lamp.point(103.5, 63.5, -197.5, 8));
        int[] round = {0};
        volumes.frame(grid, lights, CAMERA);
        volumes.order(lights, round, 1);
        now += VisibilityVolumes.RESTED_NANOS;
        jobs.holding = true;
        volumes.frame(grid, lights, CAMERA);
        volumes.order(lights, round, 1);
        assertEquals(-1, volumes.maskAt(100, 64, -200), "the plane handed over, not yet marked");
        jobs.letGo();
        volumes.frame(grid, lights, CAMERA);
        volumes.order(lights, round, 1);
        assertEquals(-1 << 1, volumes.maskAt(100, 64, -200), "marked: no shadow in the open");
        assertEquals(-1, volumes.maskAt(103, 60, -198), "under the block it may be shadowed");
        Vec3 away = new Vec3(CAMERA.x + 20, CAMERA.y, CAMERA.z);
        List<DrawnLight> moved = List.of(Lamp.point(123.5, 63.5, -197.5, 8));
        grid.set(123, 61, -198, true);
        volumes.frame(grid, moved, CAMERA);
        volumes.order(moved, round, 1);
        now += VisibilityVolumes.RESTED_NANOS;
        jobs.holding = true;
        volumes.frame(grid, moved, CAMERA);
        volumes.order(moved, round, 1);
        volumes.frame(grid, moved, away);
        volumes.order(moved, round, 1);
        jobs.letGo();
        jobs.holding = true;
        volumes.frame(grid, moved, away);
        volumes.order(moved, round, 1);
        assertEquals(-1, volumes.maskAt(120, 64, -200), "marked in the window before it moved, emptied");
        jobs.letGo();
        volumes.frame(grid, moved, away);
        volumes.order(moved, round, 1);
        assertEquals(-1 << 1, volumes.maskAt(120, 64, -200), "marked again in the window as it is");
    }

    @Test
    void aMaskJobLeftUnfinishedByClearingIsDroppedBeforeAnotherIsHandedOver() {
        VisibilityVolumes volumes = new VisibilityVolumes(() -> now, jobs.workers(Integer.MAX_VALUE));
        OcclusionGrid grid = grid();
        grid.set(95, 61, -206, true);
        grid.set(105, 61, -196, true);
        List<DrawnLight> before = List.of(Lamp.point(95.5, 63.5, -205.5, 8));
        List<DrawnLight> after = List.of(Lamp.point(105.5, 63.5, -195.5, 8));
        int[] round = {0};
        volumes.frame(grid, before, CAMERA);
        volumes.order(before, round, 1);
        now += VisibilityVolumes.RESTED_NANOS;
        jobs.holding = true;
        volumes.frame(grid, before, CAMERA);
        volumes.order(before, round, 1);
        volumes.clear();
        jobs.holding = false;
        volumes.frame(grid, after, CAMERA);
        volumes.order(after, round, 1);
        now += VisibilityVolumes.RESTED_NANOS;
        jobs.holding = true;
        for (int turn = 0; turn < 2; turn++) {
            volumes.frame(grid, after, CAMERA);
            volumes.order(after, round, 1);
            jobs.runLast();
        }
        volumes.frame(grid, after, CAMERA);
        volumes.order(after, round, 1);
        jobs.letGo();
        assertEquals(1, volumes.maskAt(105, 60, -196) & 1, "under the block the light now marked may be shadowed");
        assertEquals(0, volumes.maskAt(100, 64, -200) & 1, "and not in the open, its plane marked whole");
    }

    @Test
    void theCopyOfTheGridAJobReadsKeepsItsBlocksAsCopied() {
        OcclusionGrid grid = grid();
        grid.set(101, 65, -199, true);
        grid.setTint(102, 65, -199, RED_GLASS);
        grid.setShape(103, 65, -199, grid.shapes().nameOf(SLAB));
        OccupancyCopy copy = grid.copyOf(96, 60, -204, 108, 70, -194);
        grid.set(101, 65, -199, false);
        grid.set(104, 65, -199, true);
        grid.setTint(102, 65, -199, GlassTints.NONE);
        grid.setShape(103, 65, -199, BlockShapes.NONE);
        assertEquals(1 << (101 & 15), copy.stopsLightRow(101, 65, -199), "the block that stopped light, only it");
        assertEquals(RED_GLASS, copy.tintsOf(102, 65, -199)[SectionSlots.inSection(102, 65, -199)], "the glass");
        assertTrue(copy.shapesOf(103, 65, -199)[SectionSlots.inSection(103, 65, -199)] != BlockShapes.NONE,
            "the slab");
        assertTrue(copy.anyTints(96, 60, -204, 108, 70, -194) && copy.anyShapes(96, 60, -204, 108, 70, -194));
        assertEquals(0, copy.stopsLightRow(101, 300, -199), "nothing past the sections copied");
        assertEquals(1 << (104 & 15), grid.stopsLightRow(104, 65, -199), "the grid itself as it is now");
    }

    /**
     * Brings the lights' volumes up to date until none is at work, uploading each frame: each light's texels by its
     * entry's place, and its entry but for that place.
     */
    private Map<DrawnLight, byte[]> settled(VisibilityVolumes volumes, List<DrawnLight> lights)
        throws InterruptedException {
        OcclusionGrid grid = grid();
        for (int x = 94; x < 108; x += 2) {
            grid.set(x, 66, -200, true);
            grid.set(x, 67, -200, true);
        }
        grid.setTint(97, 66, -203, RED_GLASS);
        grid.setTint(98, 66, -203, RED_GLASS);
        grid.setShape(101, 64, -196, grid.shapes().nameOf(SLAB));
        Map<Integer, byte[]> uploads = new HashMap<>();
        for (int frame = 0; frame < MOST_FRAMES; frame++) {
            volumes.frame(grid, lights, CAMERA);
            volumes.upload(keeping(uploads));
            if (lights.stream().noneMatch(volumes::waiting) && volumes.report().contains(" 0 at work")) {
                break;
            }
            Thread.sleep(1);
        }
        Map<DrawnLight, byte[]> each = new HashMap<>();
        for (DrawnLight light : lights) {
            ByteBuffer entry = entry(volumes, light);
            byte[] texels = uploads.get(entry.getInt(PLACE));
            entry.putInt(PLACE, 0);
            byte[] both = new byte[entry.capacity() + texels.length];
            entry.get(0, both, 0, entry.capacity());
            System.arraycopy(texels, 0, both, entry.capacity(), texels.length);
            each.put(light, both);
        }
        return each;
    }

    /** An upload keeping the texels last uploaded at each place. */
    private static VisibilityVolumes.Upload keeping(Map<Integer, byte[]> uploads) {
        return (x, y, width, height, texels) -> {
            byte[] bytes = new byte[texels.remaining()];
            texels.duplicate().get(bytes);
            uploads.put(x | y << 16, bytes);
        };
    }

    /** A light's entry in the shadows' block. */
    private static ByteBuffer entry(VisibilityVolumes volumes, DrawnLight light) {
        ByteBuffer block = ByteBuffer.allocate(VisibilityVolumes.ENTRY_BYTES).order(ByteOrder.nativeOrder());
        volumes.write(block, light);
        return block;
    }

    /** A grid round the camera, every section read, holding no block that stops light. */
    private OcclusionGrid grid() {
        OcclusionGrid grid = new OcclusionGrid(new BlockShapes());
        grid.follow(CAMERA.x, CAMERA.y, CAMERA.z);
        grid.update((x, y, z, bits, tints, shapes) -> false, Long.MAX_VALUE / 2, () -> now);
        return grid;
    }

    /** A light as a backend is handed it, with shadows: a point, or a strip facing one way, which a test may move. */
    private static final class Lamp implements DrawnLight {
        private final double[] ends;
        private final double[] facing;
        /** Its reach, which a test may change. */
        float reach;
        /** How far along x it has been moved, in blocks. */
        double shift;
        /** The light whose place it took over, or null. */
        DrawnLight tookOver;

        /** Turns it about the vertical to so many radians from east. */
        void face(double turned) {
            facing[0] = Math.cos(turned);
            facing[2] = Math.sin(turned);
        }

        private Lamp(double[] ends, float reach, double[] facing) {
            this.ends = ends;
            this.reach = reach;
            this.facing = facing;
        }

        static Lamp point(double x, double y, double z, float reach) {
            return new Lamp(new double[] {x, y, z, x, y, z}, reach, new double[3]);
        }

        static Lamp strip(double x1, double y1, double z1, double x2, double y2, double z2, float reach,
            double facingX, double facingY, double facingZ) {
            return new Lamp(new double[] {x1, y1, z1, x2, y2, z2}, reach, new double[] {facingX, facingY, facingZ});
        }

        @Override
        public double x1() {
            return ends[0] + shift;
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
            return ends[3] + shift;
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
            return facing[0] != 0 || facing[1] != 0 || facing[2] != 0;
        }

        @Override
        public double facingX() {
            return facing[0];
        }

        @Override
        public double facingY() {
            return facing[1];
        }

        @Override
        public double facingZ() {
            return facing[2];
        }

        @Override
        public float fade() {
            return 1F;
        }

        @Override
        public boolean shadows() {
            return true;
        }

        @Override
        public DrawnLight tookOver() {
            return tookOver;
        }
    }
}

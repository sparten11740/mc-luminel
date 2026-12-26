package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.lights.DrawnLight;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.junit.jupiter.api.Test;

/**
 * Spot lights reaching past the others: a volume over the cone alone, dark all round it, that fits its own grid
 * whatever its cone and aim; blocks far from the camera and chunks not loaded stopping them; dark while their volume,
 * its blocks or room for it are missing, or too far off for an entry; no plane of the mask; and never another light's
 * shadows given up for theirs.
 */
class FarLightsTest {
    private static final Vec3 CAMERA = new Vec3(0.5, 70.5, 0.5);
    /** Where an entry's least corner says it waits, and its most that its light is far, in bytes. */
    private static final int WAITS_AT = 3 * Float.BYTES;
    private static final int FAR_AT = 7 * Float.BYTES;
    /** More far lights than the texture has room for. */
    private static final int TOO_MANY = 24;
    private static final int ORDINARY = 6;

    private final VisibilityVolumes volumes = new VisibilityVolumes(() -> 0);
    private final FarGrids grids = new FarGrids(new BlockShapes());
    private final OcclusionGrid round = new OcclusionGrid(new BlockShapes());

    @Test
    void theBoxHoldsAnyConeAnywayItAimsAndFitsTheGridWithADarkShell() {
        Random random = new Random(7);
        OcclusionGrid open = new OcclusionGrid(new BlockShapes());
        for (int round = 0; round < 60; round++) {
            float outer = (float) Math.toRadians(4 + random.nextInt(87));
            double[] aim = unit(random);
            DrawnLight light = spot(random.nextDouble(), random.nextDouble(), random.nextDouble(), aim,
                Math.min(96, DrawnLight.farthest(outer)), outer);
            VisibilityVolume volume = new VisibilityVolume();
            assertTrue(volume.fit(light));
            assertTrue(Math.max(volume.sizeX, Math.max(volume.sizeY, volume.sizeZ)) <= 113, () -> "cone " + outer);
            if (round % 10 == 0) {
                open.cover(volume);
                volume.begin(open, true);
                assertTrue(volume.advance(() -> false));
                sharesFollowTheCone(volume, light, random);
            }
        }
    }

    /** In open air every place in the cone sees the light, and every outermost cell of the box is dark. */
    private static void sharesFollowTheCone(VisibilityVolume volume, DrawnLight light, Random random) {
        for (int at = 0; at < 2000; at++) {
            double[] way = unit(random);
            double cosine = way[0] * light.facingX() + way[1] * light.facingY() + way[2] * light.facingZ();
            double off = light.reach() * random.nextDouble();
            if (Math.acos(Math.min(cosine, 1)) < light.coneOuter()) {
                assertEquals(1F, volume.shareAt((int) Math.floor(light.x1() + off * way[0]),
                    (int) Math.floor(light.y1() + off * way[1]), (int) Math.floor(light.z1() + off * way[2])));
            }
            int x = volume.leastX + random.nextInt(volume.sizeX);
            int y = volume.leastY + random.nextInt(volume.sizeY);
            assertEquals(0F, volume.shareAt(x, y, volume.leastZ));
            assertEquals(0F, volume.shareAt(x, y, volume.leastZ + volume.sizeZ - 1));
        }
    }

    @Test
    void aLampInAClosedRoomFarFromTheCameraStaysBehindItsWalls() {
        DrawnLight lamp = spot(80.5, 70.5, 0.5, new double[] {-1, 0, 0}, 96, 0.5F);
        frame(List.of(lamp), true);
        assertEquals(1F, seen(lamp, 78, 70, 0), "its own room");
        assertEquals(0F, seen(lamp, 60, 70, 0), "past its wall, out of the grid round the camera");
        assertEquals(0F, seen(lamp, 0, 70, 0), "beside the camera");
    }

    @Test
    void aChunkNotLoadedStopsItUntilItArrives() {
        DrawnLight lamp = spot(80.5, 90.5, 0.5, new double[] {-1, 0, 0}, 96, 0.5F);
        frame(List.of(lamp), false);
        assertEquals(1F, seen(lamp, 66, 90, 0));
        assertEquals(0F, seen(lamp, 40, 90, 0), "past the chunk at 48 to 63, which is not there");
        grids.chunkChanged(3, 0);
        frame(List.of(lamp), true);
        frame(List.of(lamp), true);
        assertEquals(1F, seen(lamp, 40, 90, 0));
    }

    @Test
    void itIsDarkUntilItsBlocksAreReadAndItsOwnVolumeIsThere() {
        DrawnLight before = spot(0.5, 90.5, 0.5, new double[] {1, 0, 0}, 32, 0.5F);
        frame(List.of(before), true);
        assertFalse(dark(before));
        DrawnLight lamp = spot(0.5, 90.5, 0.5, new double[] {1, 0, 0}, 96, 0.5F);
        volumes.frame(round, grids, null, List.of(lamp), CAMERA);
        assertNull(grids.of(lamp));
        assertTrue(dark(lamp) && volumes.waiting(lamp), "no block of its cone read");
        frame(List.of(lamp), true);
        assertFalse(dark(lamp) || volumes.waiting(lamp));
        assertEquals(1F, entry(lamp).getFloat(FAR_AT), "its shadows count however far the camera is");
        assertEquals(0F, entry(before).getFloat(FAR_AT));
        volumes.frame(round, grids, null, List.of(lamp), new Vec3(-600, 70, 0));
        assertTrue(dark(lamp), "too far from the camera for an entry to say where its volume lies");
    }

    @Test
    void whereRoomRunsOutTheyAreDarkAndNoOtherLightLosesItsShadows() {
        List<DrawnLight> lights = new ArrayList<>();
        for (int at = 0; at < TOO_MANY; at++) {
            lights.add(spot(at + 0.5, 90.5, 0.5, new double[] {1, 0, 0}, 96, 0.5F));
        }
        frame(lights, true);
        assertTrue(lights.stream().anyMatch(this::dark) && lights.stream().anyMatch(light -> !dark(light)));
        for (int at = 0; at < ORDINARY; at++) {
            lights.add(spot(at + 0.5, 90.5, 8.5, new double[] {1, 0, 0}, 32, 0.5F));
        }
        frame(lights, true);
        frame(lights, true);
        for (DrawnLight light : lights) {
            assertFalse(volumes.lacksRoom(light));
            assertEquals(dark(light), volumes.waiting(light));
            assertTrue(light.reach() > 32 || !dark(light), "the others are shown with their shadows");
            assertEquals(entry(light).getFloat(0) <= -VisibilityVolumes.EVERYWHERE, false, "none shines through walls");
        }
        List<Boolean> before = lights.stream().map(this::dark).toList();
        frame(lights, true);
        assertEquals(before, lights.stream().map(this::dark).toList(), "and which are dark stays so");
    }

    @Test
    void aMovingLightDoesNotKeepOneFromItsFirstVolume() {
        VisibilityVolumes oneAFrame = new VisibilityVolumes(() -> 0, Workers.inline(1));
        DrawnLight far = spot(0.5, 90.5, 0.5, new double[] {1, 0, 0}, 96, 0.5F);
        DrawnLight ordinary = spot(0.5, 70.5, 0.5, new double[] {1, 0, 0}, 32, 0.5F);
        frame(List.of(far), true);
        ShipPlace moving = new ShipPlace();
        for (int at = 0; at < 4; at++) {
            DrawnLight moved = moving.at(ordinary, new Matrix4d().translation(at, 0, 0));
            oneAFrame.frame(round, grids, null, List.of(far, moved), CAMERA);
        }
        assertFalse(oneAFrame.waiting(far));
    }

    @Test
    void oneMadeToReachFartherAsItShinesWaitsForItsOwnVolume() {
        ShipPlace place = new ShipPlace();
        DrawnLight lamp = place.at(spot(0.5, 90.5, 0.5, new double[] {1, 0, 0}, 32, 0.5F), new Matrix4d());
        frame(List.of(lamp), true);
        assertFalse(dark(lamp) || volumes.waiting(lamp));
        assertSame(lamp, place.at(spot(0.5, 90.5, 0.5, new double[] {1, 0, 0}, 96, 0.5F), new Matrix4d()));
        volumes.frame(round, grids, null, List.of(lamp), CAMERA);
        assertTrue(dark(lamp) && volumes.waiting(lamp), "no block of its cone read");
        frame(List.of(lamp), true);
        assertFalse(dark(lamp) || volumes.waiting(lamp));
    }

    @Test
    void aMovingLightDoesNotKeepOneMadeToReachFartherDark() {
        VisibilityVolumes oneAFrame = new VisibilityVolumes(() -> 0, Workers.inline(1));
        DrawnLight ordinary = spot(0.5, 70.5, 0.5, new double[] {1, 0, 0}, 32, 0.5F);
        ShipPlace place = new ShipPlace();
        ShipPlace moving = new ShipPlace();
        for (int at = 0; at < 8; at++) {
            DrawnLight lamp = place.at(spot(0.5, 90.5, 0.5, new double[] {1, 0, 0}, at < 4 ? 32 : 96, 0.5F),
                new Matrix4d());
            frame(List.of(lamp), true);
            DrawnLight moved = moving.at(ordinary, new Matrix4d().translation(at, 0, 0));
            oneAFrame.frame(round, grids, null, List.of(lamp, moved), CAMERA);
        }
        assertFalse(dark(oneAFrame, place));
    }

    @Test
    void onlyAsManyGetAGridAsMayHaveRoom() {
        List<DrawnLight> lights = new ArrayList<>();
        for (int at = 0; at < 60; at++) {
            lights.add(spot(at + 0.5, 90.5, 0.5, new double[] {1, 0, 0}, 96, 0.1F));
        }
        frame(lights, true);
        assertEquals(32, lights.stream().filter(light -> grids.of(light) != null).count());
        assertTrue(dark(lights.get(59)));
    }

    @Test
    void aBlockWrappingItsShapeOutsideTheConeKeepsNoShareOfAnEarlierVolume() {
        BlockShapes shapes = new BlockShapes();
        int lectern = shapes.nameOf(new byte[] {0, 0, 0, 16, 2, 16, 4, 2, 4, 12, 14, 12});
        VisibilityVolume volume = new VisibilityVolume();
        for (double up : new double[] {0.3, -0.3}) {
            OcclusionGrid grid = new OcclusionGrid(shapes);
            double level = Math.sqrt(1 - up * up);
            assertTrue(volume.fit(spot(0.5, 90.5, 0.5, new double[] {level, up, 0}, 60, 0.3F)));
            grid.cover(volume);
            grid.update((x, y, z, bits, tints, names) -> readWall(x, names, lectern), Long.MAX_VALUE / 2, () -> 0);
            volume.begin(grid, true);
            volume.advance(() -> false);
        }
        // The two boxes are alike, so where the first light shone up the second's cells lie outside its cone.
        for (int y = volume.leastY; y < volume.leastY + volume.sizeY; y++) {
            assertTrue(volume.shareAt(20, y, 0) > 0 || volume.sideShareAt(20, y, 0, 0) == 0, "at height " + y);
        }
    }

    @Test
    void theyTakeNoPlaneOfTheMask() {
        DrawnLight far = spot(0.5, 90.5, 0.5, new double[] {1, 0, 0}, 96, 0.5F);
        DrawnLight other = spot(0.5, 90.5, 0.5, new double[] {1, 0, 0}, 32, 0.5F);
        List<DrawnLight> lights = List.of(far, other);
        frame(lights, true);
        int[] order = {0, 1};
        volumes.order(lights, order, 2);
        assertEquals(1, order[0], "written behind the others");
        assertEquals(1, volumes.planes());
    }

    @Test
    void theBeamOfOneShowsHoweverFarOffItsLampIs() {
        DrawnLight far = new TestSpot(100, 70, 0, -1, 0, 0, 96, 0.3F, 0.5F, 0.4F);
        DrawnLight other = new TestSpot(100, 70, 0, -1, 0, 0, 32, 0.3F, 0.5F, 0.4F);
        assertEquals(0.4F, (float) HazeBlock.shown(far, CAMERA));
        assertEquals(0, HazeBlock.shown(other, CAMERA));
    }

    /** Draws a frame of the lights, its far ones' blocks read whole, one chunk shut unless {@code loaded}. */
    private void frame(List<DrawnLight> lights, boolean loaded) {
        round.follow(CAMERA.x, CAMERA.y, CAMERA.z);
        round.update(FarLightsTest::read, Long.MAX_VALUE / 2, () -> 0);
        grids.frame(lights, loaded ? FarLightsTest::read : FarLightsTest::readShut, Long.MAX_VALUE / 2, () -> 0);
        volumes.frame(round, grids, null, lights, CAMERA);
    }

    /** A level holding nothing but a wall of blocks of that shape's name at x 20. */
    private static boolean readWall(int sectionX, byte[] names, int name) {
        for (int block = 4; sectionX == 1 && block < names.length; block += 16) {
            names[block] = (byte) name;
        }
        return false;
    }

    /** {@link #read} with all of the chunks at 48 to 63 stopping light. */
    private static boolean readShut(int sectionX, int sectionY, int sectionZ, long[] bits, int[] tints, byte[] shapes) {
        Arrays.fill(bits, sectionX == 3 ? -1 : 0);
        return read(sectionX, sectionY, sectionZ, bits, tints, shapes);
    }

    /** A level holding nothing but a closed room of 74 to 86 by 64 to 76 by -6 to 6. */
    private static boolean read(int sectionX, int sectionY, int sectionZ, long[] bits, int[] tints, byte[] shapes) {
        for (int block = 0; block < SectionSlots.SECTION_VOLUME; block++) {
            int x = Math.abs((sectionX << 4) + (block & 15) - 80);
            int y = Math.abs((sectionY << 4) + (block >> 8) - 70);
            int z = Math.abs((sectionZ << 4) + (block >> 4 & 15));
            if (Math.max(x, Math.max(y, z)) == 6) {
                bits[block >> 6] |= 1L << block;
            }
        }
        return false;
    }

    private static DrawnLight spot(double x, double y, double z, double[] aim, float reach, float outer) {
        return new TestSpot(x, y, z, aim[0], aim[1], aim[2], reach, outer / 2, outer, 0F);
    }

    private static double[] unit(Random random) {
        double[] way = {random.nextGaussian(), random.nextGaussian(), random.nextGaussian()};
        double length = Math.sqrt(way[0] * way[0] + way[1] * way[1] + way[2] * way[2]);
        return new double[] {way[0] / length, way[1] / length, way[2] / length};
    }

    /** The share of the light its volume, worked out from its grid as read, holds at a block. */
    private float seen(DrawnLight light, int x, int y, int z) {
        VisibilityVolume volume = new VisibilityVolume();
        volume.fit(light);
        volume.begin(grids.of(light), true);
        volume.advance(() -> false);
        return volume.shareAt(x, y, z);
    }

    private boolean dark(DrawnLight light) {
        return dark(volumes, light);
    }

    private static boolean dark(VisibilityVolumes volumes, DrawnLight light) {
        return entry(volumes, light).getFloat(WAITS_AT) > 0.5F;
    }

    private ByteBuffer entry(DrawnLight light) {
        return entry(volumes, light);
    }

    private static ByteBuffer entry(VisibilityVolumes volumes, DrawnLight light) {
        ByteBuffer into = ByteBuffer.allocate(VisibilityVolumes.ENTRY_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        volumes.write(into, light);
        return into.flip();
    }
}

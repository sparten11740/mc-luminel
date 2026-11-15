package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.backend.DrawnLight;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * A light's visibility volume: all of the light in open air, none behind a wall, a pillar's shadow as wide as the
 * pillar hides, a lamp's own block hiding nothing, a light near a solid block's face shining from beyond it, a
 * strip on a wall lighting the room before it and not the one behind, and the same shares whether or not rays missing
 * the box round the solid blocks are marched.
 */
class VisibilityVolumeTest {
    /** The height the tests' lights hang at, in the middle of a section. */
    private static final int Y = 72;
    /** A share as close as the tests ask: a byte's step. */
    private static final float CLOSE = 1 / 255F;

    private final Set<Long> solid = new HashSet<>();

    @Test
    void openAirLetsAllOfTheLightThrough() {
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(17, volume.sizeX);
        for (int x = -5; x <= 5; x++) {
            for (int z = -5; z <= 5; z++) {
                assertEquals(1F, volume.shareAt(x, Y - 3, z), CLOSE, "within the reach");
            }
        }
        assertEquals(0F, volume.shareAt(8, Y + 8, 8), CLOSE, "beyond the reach, where the shader never reads");
    }

    @Test
    void aWallKeepsTheLightOffWhatLiesBehindIt() {
        fill(3, Y - 8, -8, 3, Y + 8, 8);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(1F, volume.shareAt(2, Y, 0), CLOSE, "before the wall");
        assertEquals(0F, volume.shareAt(4, Y, 0), CLOSE, "behind the wall");
        assertEquals(0F, volume.shareAt(8, Y + 3, 3), CLOSE, "behind the wall, off to one side");
    }

    @Test
    void aPillarsShadowIsAsWideAsThePillarHides() {
        fill(2, Y - 8, 0, 2, Y + 8, 0);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(0F, volume.shareAt(8, Y, 0), CLOSE, "straight behind the pillar");
        assertEquals(0F, volume.shareAt(8, Y, -2), CLOSE, "within the shadow's edge, which widens behind it");
        assertEquals(0F, volume.shareAt(8, Y, 2), CLOSE, "the same the other way");
        assertEquals(1F, volume.shareAt(8, Y, 3), CLOSE, "past the shadow's edge");
        assertEquals(1F, volume.shareAt(5, Y, 5), CLOSE, "well off to its side");
    }

    @Test
    void aLampsOwnBlockHidesNothingRoundIt() {
        fill(0, Y, 0, 0, Y, 0);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 6));
        assertEquals(1F, volume.shareAt(1, Y, 0), CLOSE);
        assertEquals(1F, volume.shareAt(0, Y + 1, 0), CLOSE);
        assertEquals(1F, volume.shareAt(3, Y - 1, 2), CLOSE);
    }

    @Test
    void aLightNearASolidFaceShinesFromBeyondIt() {
        fill(3, Y - 8, -8, 3, Y + 8, 8);
        VisibilityVolume volume = worked(point(3.1, Y + 0.5, 0.5, 8));
        assertEquals(1F, volume.shareAt(2, Y, 0), CLOSE, "the room it faces");
        assertEquals(0F, volume.shareAt(4, Y, 0), CLOSE, "the room behind the wall");
    }

    @Test
    void aStripOnAWallLightsTheRoomBeforeItAndNotTheOneBehind() {
        fill(3, Y - 8, -8, 3, Y + 8, 8);
        VisibilityVolume volume = worked(new TestLight(3, Y + 0.5, -3, 3, Y + 0.5, 3, 8, -1, 0, 0));
        assertEquals(1F, volume.shareAt(2, Y, 0), CLOSE, "the wall's own face");
        assertEquals(1F, volume.shareAt(-2, Y - 2, 4), CLOSE, "the room it faces");
        assertEquals(0F, volume.shareAt(4, Y, 0), CLOSE, "the room behind the wall");
    }

    @Test
    void theClearBoxFillsARoomAndStopsAtAShadow() {
        fill(-5, Y - 2, -5, 5, Y + 3, 5);
        clear(-4, Y - 1, -4, 4, Y + 2, 4);
        VisibilityVolume room = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(-4 - room.leastX, room.clearLeast[0], "out to the room's west wall");
        assertEquals(4 - room.leastX, room.clearMost[0]);
        assertEquals(Y - 1 - room.leastY, room.clearLeast[1], "down to its floor");
        assertEquals(Y + 2 - room.leastY, room.clearMost[1], "up to its ceiling");
        solid.clear();
        fill(3, Y - 8, -8, 3, Y + 8, 8);
        VisibilityVolume walled = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(2 - walled.leastX, walled.clearMost[0], "up to the wall, whose far side is dark");
        assertEquals(0, walled.clearLeast[0], "the open side out to the box's edge, past the reach");
    }

    @Test
    void raysMissingTheBoxOfSolidBlocksAreClearAsTheMarchFindsThem() {
        Random random = new Random(20261115L);
        List<DrawnLight> lights = List.of(point(0.5, Y + 0.5, 0.5, 8), point(-3.2, Y + 1.9, 2.7, 6),
            new TestLight(-3, Y + 0.5, -3, 3, Y + 2.5, 3, 7, 0, 0, 0),
            new TestLight(3, Y + 0.5, -3, 3, Y + 0.5, 3, 8, -1, 0, 0));
        for (int scene = 0; scene < 12; scene++) {
            solid.clear();
            if (scene % 2 == 0) {
                scatter(random, 4 + scene * 4, -10, Y - 10, -10, 10, Y - 1, 10);
            } else {
                scatter(random, 4 + scene * 4, 5, Y - 5, 5, 10, Y + 5, 10);
            }
            for (DrawnLight light : lights) {
                assertSameShares(light, "scene " + scene);
            }
        }
    }

    /**
     * Sets that many blocks solid at random within a box clear of the lights' stretches, so that their rays are put to
     * the box test: its least block's x, y and z, then its most's.
     */
    private void scatter(Random random, int count, int x1, int y1, int z1, int x2, int y2, int z2) {
        for (int i = 0; i < count; i++) {
            int x = x1 + random.nextInt(x2 - x1 + 1);
            int y = y1 + random.nextInt(y2 - y1 + 1);
            int z = z1 + random.nextInt(z2 - z1 + 1);
            fill(x, y, z, x, y, z);
        }
    }

    /**
     * Works a light's volume out with the box test and without it, and finds every cell's share and the clear box
     * alike.
     */
    private void assertSameShares(DrawnLight light, String scene) {
        VisibilityVolume tested = worked(light);
        VisibilityVolume marched = new VisibilityVolume();
        marched.boxTest = false;
        assertTrue(marched.fit(light));
        marched.begin(grid(light.x1(), light.y1(), light.z1()), light.hasFacing());
        assertTrue(marched.advance(Long.MAX_VALUE, System::nanoTime));
        for (int z = 0; z < tested.sizeZ; z++) {
            for (int y = 0; y < tested.sizeY; y++) {
                assertSameRow(tested, marched, y, z, scene);
            }
        }
        assertEquals(Arrays.toString(marched.clearLeast), Arrays.toString(tested.clearLeast), scene);
        assertEquals(Arrays.toString(marched.clearMost), Arrays.toString(tested.clearMost), scene);
    }

    private static void assertSameRow(VisibilityVolume tested, VisibilityVolume marched, int y, int z, String scene) {
        for (int x = 0; x < tested.sizeX; x++) {
            int atX = tested.leastX + x;
            int atY = tested.leastY + y;
            int atZ = tested.leastZ + z;
            assertEquals(marched.shareAt(atX, atY, atZ), tested.shareAt(atX, atY, atZ),
                scene + ", the cell at " + atX + ", " + atY + ", " + atZ);
        }
    }

    private OcclusionGrid grid(double x, double y, double z) {
        OcclusionGrid grid = new OcclusionGrid();
        grid.follow(x, y, z);
        grid.update(this::read, Long.MAX_VALUE / 2, System::nanoTime);
        return grid;
    }

    private VisibilityVolume worked(DrawnLight light) {
        VisibilityVolume volume = new VisibilityVolume();
        assertTrue(volume.fit(light));
        volume.begin(grid(light.x1(), light.y1(), light.z1()), light.hasFacing());
        assertTrue(volume.advance(Long.MAX_VALUE, System::nanoTime));
        return volume;
    }

    private void fill(int x1, int y1, int z1, int x2, int y2, int z2) {
        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) {
                    solid.add(key(x, y, z));
                }
            }
        }
    }

    private void clear(int x1, int y1, int z1, int x2, int y2, int z2) {
        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) {
                    solid.remove(key(x, y, z));
                }
            }
        }
    }

    private void read(int sectionX, int sectionY, int sectionZ, long[] bits) {
        for (int block = 0; block < OcclusionGrid.SECTION_BITS; block++) {
            int x = sectionX * 16 + (block & 15);
            int z = sectionZ * 16 + (block >> 4 & 15);
            int y = sectionY * 16 + (block >> 8);
            if (solid.contains(key(x, y, z))) {
                bits[block >> 6] |= 1L << block;
            }
        }
    }

    private static long key(int x, int y, int z) {
        return ((long) x & 0xFFFFF) | ((long) y & 0xFFFFF) << 20 | ((long) z & 0xFFFFF) << 40;
    }

    private static DrawnLight point(double x, double y, double z, float reach) {
        return new TestLight(x, y, z, x, y, z, reach, 0, 0, 0);
    }

    /** A light as a backend is handed it, with shadows. */
    private record TestLight(double x1, double y1, double z1, double x2, double y2, double z2, float reach,
        double facingX, double facingY, double facingZ) implements DrawnLight {
        @Override
        public int colour() {
            return 0xFFFFFF;
        }

        @Override
        public float intensity() {
            return 1F;
        }

        @Override
        public boolean hasFacing() {
            return facingX != 0 || facingY != 0 || facingZ != 0;
        }

        @Override
        public float fade() {
            return 1F;
        }

        @Override
        public boolean shadows() {
            return true;
        }
    }
}

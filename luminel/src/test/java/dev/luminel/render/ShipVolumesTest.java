package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.backend.DrawnLight;
import dev.luminel.backend.Ship;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

/**
 * Ships' shadows as the visibility volumes keep them: a light a ship may shadow gains a ship volume, read from the
 * ship's grid at its place in the ship's plot, and a ship entry its world entry names; a light aboard waits unshown
 * for its ship volume, a light in the world is shown without the ship's shadow until its is ready; the entry's matrix
 * takes a place from the camera's block to the volume's cells within a thousandth of a cell, 20 million blocks out; as
 * the ship moves, a light aboard keeps its ship volume and a light in the world has its worked out again, the one it
 * had moving with the hull meanwhile; and the nearest 128 lights take the entries.
 */
class ShipVolumesTest {
    /** The camera, in the middle of a block, so the camera's block is (100, 64, -200). */
    private static final Vec3 CAMERA = new Vec3(100.5, 64.5, -199.5);
    /** The least block of the ship's plot, where its deck lies, 20 million blocks out. */
    private static final int PLOT_X = 20_480_100;
    private static final int PLOT_Y = 128;
    private static final int PLOT_Z = 20_480_100;
    /** The ship's deck, a square of so many blocks a side, and where its least block is drawn in the world. */
    private static final int DECK = 5;
    private static final Vector3d DECK_AT = new Vector3d(102, 62, -198);
    /** How far a clock that is always late moves at each reading, in nanoseconds: past any frame's budget. */
    private static final long LATE_STEP = 2 * VisibilityVolumes.BUDGET_NANOS;
    /** A vec4 of an entry, in bytes, and where a world entry's ship entry number lies. */
    private static final int VEC4 = 16;
    private static final int SHIP_NUMBER = 2 * VEC4 + 12;
    /** Where a ship entry's clear box, its waiting flag and its rectangle's place lie. */
    private static final int SHIP_CLEAR = 3 * VEC4;
    private static final int SHIP_WAITING = 3 * VEC4 + 12;
    private static final int SHIP_PLACE = 5 * VEC4 + 4;
    /** How closely the shader's matrix must place a place in the volume's cells, in cells. */
    private static final double THOUSANDTH = 1e-3;

    private final ShipGrids grids = new ShipGrids();
    private final ShipShadows shadows = new ShipShadows(grids);
    /** The clock the volumes read, in nanoseconds, and how far it moves at each reading. */
    private long now;
    private long step;
    private final VisibilityVolumes volumes = new VisibilityVolumes(() -> now += step);
    private final OcclusionGrid world = new OcclusionGrid();

    /** The world round the camera holds nothing that stops light; every section read. */
    ShipVolumesTest() {
        world.follow(CAMERA.x, CAMERA.y, CAMERA.z);
        world.update((x, y, z, bits) -> { }, Long.MAX_VALUE / 2, () -> 0L);
    }

    @Test
    void aLightAboardWaitsUnshownForItsShipVolumeAndItsEntryNamesItsShipEntry() {
        Ship ship = ship(new Matrix4d().translation(DECK_AT).translate(-PLOT_X, -PLOT_Y, -PLOT_Z));
        TestLight aboard = TestLight.aboard(ship, PLOT_X + 2.5, PLOT_Y + 2.5, PLOT_Z + 2.5, 8);
        step = LATE_STEP;
        frame(ship, aboard);
        assertEquals(1, entry(aboard).getInt(SHIP_NUMBER), "its world entry names the first ship entry");
        assertEquals(1F, shipEntry(0).getFloat(SHIP_WAITING), "which waits");
        assertTrue(shipEntry(0).getFloat(SHIP_CLEAR) > shipEntry(0).getFloat(SHIP_CLEAR + VEC4), "holding no place");
        step = 0;
        frame(ship, aboard);
        assertEquals(1, entry(aboard).getInt(SHIP_NUMBER));
        assertEquals(0F, shipEntry(0).getFloat(SHIP_WAITING), "shown once its ship volume is done");
    }

    @Test
    void aLightInTheWorldIsShownWithoutTheShipsShadowUntilItsShipVolumeIsReady() {
        Ship ship = ship(new Matrix4d().translation(DECK_AT).translate(-PLOT_X, -PLOT_Y, -PLOT_Z));
        TestLight near = TestLight.inWorld(DECK_AT.x + 2.5, DECK_AT.y + 3.5, DECK_AT.z - 1.5, 8);
        TestLight far = TestLight.inWorld(DECK_AT.x - 20.5, DECK_AT.y + 3.5, DECK_AT.z, 8);
        step = LATE_STEP;
        frame(ship, near, far);
        assertEquals(0, entry(near).getInt(SHIP_NUMBER), "no ship entry while its ship volume is worked out");
        step = 0;
        frame(ship, near, far);
        assertEquals(1, entry(near).getInt(SHIP_NUMBER), "one once it is shown");
        assertEquals(0, entry(far).getInt(SHIP_NUMBER), "none for a light no ship's box comes within reach of");
    }

    @Test
    void theEntrysMatrixTakesAPlaceToTheVolumesCellsWithinAThousandthOfACell() {
        Vector3d rotationPoint = new Vector3d(PLOT_X + 2.5, PLOT_Y + 0.5, PLOT_Z + 2.5);
        Matrix4d plotToWorld = new Matrix4d().translation(104.25, 63.5, -195.75).rotateY(0.6).rotateX(0.2)
            .translate(rotationPoint.negate(new Vector3d()));
        Ship ship = ship(plotToWorld);
        TestLight near = TestLight.inWorld(103.3, 66.7, -194.1, 8);
        frame(ship, near);
        Matrix4dc worldToPlot = new Matrix4d(plotToWorld).invertAffine();
        Vector3d inPlot = worldToPlot.transformPosition(new Vector3d(near.x, near.y, near.z));
        Vector3d least = new Vector3d(Math.floor(inPlot.x) - 8, Math.floor(inPlot.y) - 8, Math.floor(inPlot.z) - 8);
        ByteBuffer entry = shipEntry(0);
        for (double[] place : new double[][] {{0.25, 0.5, 0.75}, {7.9, -3.2, 11.6}, {-19.3, 4.4, -0.6}, {3, 2, 9}}) {
            Vector3d exact = worldToPlot.transformPosition(new Vector3d(place[0] + 100, place[1] + 64, place[2] - 200))
                .sub(least).sub(0.5, 0.5, 0.5);
            for (int axis = 0; axis < 3; axis++) {
                assertEquals(exact.get(axis), cellOf(entry, axis, place), THOUSANDTH, "axis " + axis);
            }
        }
    }

    @Test
    void asTheShipMovesALightAboardKeepsItsShipVolumeAndOneInTheWorldHasItsWorkedOutAgain() {
        Matrix4d plotToWorld = new Matrix4d().translation(DECK_AT).translate(-PLOT_X, -PLOT_Y, -PLOT_Z);
        Ship ship = ship(plotToWorld);
        TestLight aboard = TestLight.aboard(ship, PLOT_X + 2.5, PLOT_Y + 2.5, PLOT_Z + 2.5, 8);
        TestLight near = TestLight.inWorld(DECK_AT.x + 2.5, DECK_AT.y + 3.5, DECK_AT.z - 1.5, 8);
        frame(ship, aboard, near);
        int aboardWorld = entry(aboard).getInt(2 * VEC4 + 8);
        int aboardShip = shipEntry(entry(aboard).getInt(SHIP_NUMBER) - 1).getInt(SHIP_PLACE);
        int nearWorld = entry(near).getInt(2 * VEC4 + 8);
        int nearShip = shipEntry(entry(near).getInt(SHIP_NUMBER) - 1).getInt(SHIP_PLACE);
        volumes.upload((x, y, width, height, texels) -> { });
        Vector3d deckBlock = new Vector3d(PLOT_X + 0.5, PLOT_Y + 0.5, PLOT_Z + 0.5);
        double[] before = cellsOf(near, deckBlock, plotToWorld);
        Matrix4d moved = new Matrix4d().translation(0.5, 0, 0.25).mul(plotToWorld);
        Ship movedShip = ship(moved, ship.id());
        aboard.carry(movedShip);
        step = LATE_STEP;
        frame(movedShip, aboard, near);
        double[] meanwhile = cellsOf(near, deckBlock, moved);
        for (int axis = 0; axis < 3; axis++) {
            assertEquals(before[axis], meanwhile[axis], THOUSANDTH, "the old ship volume moves with the hull");
        }
        step = 0;
        for (int frame = 0; frame < 4; frame++) {
            frame(movedShip, aboard, near);
        }
        List<Integer> uploaded = new ArrayList<>();
        volumes.upload((x, y, width, height, texels) -> uploaded.add(x | y << 16));
        assertTrue(uploaded.contains(aboardWorld), "the light aboard moved in the world");
        assertTrue(uploaded.contains(nearShip), "the light in the world moved in the ship's frame");
        assertTrue(!uploaded.contains(aboardShip), "the light aboard stood still in the ship's frame");
        assertTrue(!uploaded.contains(nearWorld), "the light in the world stood still in it");
    }

    @Test
    void theNearestLightsTakeTheShipEntries() {
        Ship ship = new Ship(UUID.randomUUID(), PLOT_X, PLOT_Y, PLOT_Z, PLOT_X + 31, PLOT_Y, PLOT_Z + 31,
            new Matrix4d().translation(84, 62, -216).translate(-PLOT_X, -PLOT_Y, -PLOT_Z));
        List<DrawnLight> lights = new ArrayList<>();
        for (int i = 0; i < VisibilityVolumes.MOST_SHIP_ENTRIES + 2; i++) {
            lights.add(TestLight.inWorld(84.5 + i % 12 * 2.5, 64.5, -215.5 + i / 12 * 2.5, 2));
        }
        frame(ship, lights.toArray(DrawnLight[]::new));
        ByteBuffer block = ByteBuffer.allocateDirect(VisibilityVolumes.SHIP_BLOCK_BYTES).order(ByteOrder.nativeOrder());
        assertEquals(VisibilityVolumes.MOST_SHIP_ENTRIES, volumes.writeShipEntries(block));
        assertEquals(VisibilityVolumes.SHIP_BLOCK_BYTES, block.position(), "filling the block, 96 bytes an entry");
        DrawnLight nearest = lights.stream().min((a, b) -> Double.compare(VisibilityVolumes.distanceFrom(a, CAMERA),
            VisibilityVolumes.distanceFrom(b, CAMERA))).orElseThrow();
        assertEquals(1, entry(nearest).getInt(SHIP_NUMBER), "the nearest first");
        long without = lights.stream().filter(light -> entry(light).getInt(SHIP_NUMBER) == 0).count();
        assertEquals(2, without, "the two farthest left without");
    }

    /** A frame of those lights with that ship near: the ships named, their grids read whole, the volumes worked on. */
    private void frame(Ship ship, DrawnLight... lights) {
        shadows.frame(List.of(ship), List.of(lights), CAMERA);
        grids.frame(shadows.ships(), this::readPlot, Long.MAX_VALUE / 4, () -> 0L);
        volumes.frame(world, shadows, List.of(lights), CAMERA);
    }

    /** The ship of the tests: its five by five deck at the plot's least corner, drawn by that transform. */
    private static Ship ship(Matrix4dc plotToWorld) {
        return ship(plotToWorld, UUID.randomUUID());
    }

    private static Ship ship(Matrix4dc plotToWorld, UUID id) {
        return new Ship(id, PLOT_X, PLOT_Y, PLOT_Z, PLOT_X + DECK - 1, PLOT_Y, PLOT_Z + DECK - 1, plotToWorld);
    }

    /** The plot's level: its deck of blocks that stop light, read for a ship's grid. */
    private void readPlot(int sectionX, int sectionY, int sectionZ, long[] bits) {
        for (int block = 0; block < OcclusionGrid.SECTION_BITS; block++) {
            int x = sectionX * 16 + (block & 15);
            int z = sectionZ * 16 + (block >> 4 & 15);
            int y = sectionY * 16 + (block >> 8);
            if (y == PLOT_Y && x >= PLOT_X && x < PLOT_X + DECK && z >= PLOT_Z && z < PLOT_Z + DECK) {
                bits[block >> 6] |= 1L << block;
            }
        }
    }

    /** A light's world entry. */
    private ByteBuffer entry(DrawnLight light) {
        ByteBuffer block = ByteBuffer.allocateDirect(VisibilityVolumes.ENTRY_BYTES).order(ByteOrder.nativeOrder());
        volumes.write(block, light);
        return block;
    }

    /** The ship entry of that number, counted from 0. */
    private ByteBuffer shipEntry(int number) {
        ByteBuffer block = ByteBuffer.allocateDirect(VisibilityVolumes.SHIP_BLOCK_BYTES).order(ByteOrder.nativeOrder());
        volumes.writeShipEntries(block);
        return block.position(number * VisibilityVolumes.SHIP_ENTRY_BYTES).slice().order(ByteOrder.nativeOrder());
    }

    /**
     * Where a place, in blocks from the camera's block, falls in an entry's ship volume along one axis, in cells, as
     * the shader finds it: the matrix's row in floats, multiplied and added in floats.
     */
    private static double cellOf(ByteBuffer entry, int axis, double[] place) {
        int row = axis * VEC4;
        return entry.getFloat(row) * (float) place[0] + entry.getFloat(row + 4) * (float) place[1]
            + entry.getFloat(row + 8) * (float) place[2] + entry.getFloat(row + 12);
    }

    /** Where a block of the plot, drawn by that transform, falls in a light's ship volume, as the shader finds it. */
    private double[] cellsOf(DrawnLight light, Vector3d plotBlock, Matrix4dc plotToWorld) {
        Vector3d inWorld = plotToWorld.transformPosition(new Vector3d(plotBlock));
        double[] place = {inWorld.x - 100, inWorld.y - 64, inWorld.z + 200};
        ByteBuffer entry = shipEntry(entry(light).getInt(SHIP_NUMBER) - 1);
        return new double[] {cellOf(entry, 0, place), cellOf(entry, 1, place), cellOf(entry, 2, place)};
    }

    /** A point light as a backend is handed it, in the world or aboard a ship, which a test may carry with its ship. */
    private static final class TestLight implements DrawnLight {
        double x;
        double y;
        double z;
        final float reach;
        /** The ship it lies aboard, and its place in the ship's plot, or null for a light in the world. */
        Ship ship;
        final DrawnLight given;

        private TestLight(double x, double y, double z, float reach, Ship ship, DrawnLight given) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.reach = reach;
            this.ship = ship;
            this.given = given;
        }

        static TestLight inWorld(double x, double y, double z, float reach) {
            return new TestLight(x, y, z, reach, null, null);
        }

        /** A light given at a place in a ship's plot, drawn where the ship shows it. */
        static TestLight aboard(Ship ship, double x, double y, double z, float reach) {
            TestLight light = new TestLight(0, 0, 0, reach, ship, inWorld(x, y, z, reach));
            light.carry(ship);
            return light;
        }

        /** Puts the light where its ship, as it is now, shows its place in the plot. */
        void carry(Ship now) {
            ship = now;
            Vector3d at = now.plotToWorld().transformPosition(new Vector3d(given.x1(), given.y1(), given.z1()));
            x = at.x;
            y = at.y;
            z = at.z;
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
        public int colour() {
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
            return true;
        }

        @Override
        public Ship ship() {
            return ship;
        }

        @Override
        public DrawnLight inLevel() {
            return given == null ? this : given;
        }
    }
}

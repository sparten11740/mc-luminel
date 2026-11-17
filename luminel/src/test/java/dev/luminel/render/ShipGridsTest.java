package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.lights.Ship;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.joml.Matrix4d;
import org.junit.jupiter.api.Test;

/**
 * The ships' grids as the client keeps them: one for each ship a frame's lights need, read within the budget, kept
 * half a minute after, made again once outgrown, told of changes at their plot places, and none past the caps, the
 * shapes they hold among the bytes, none past them.
 */
class ShipGridsTest {
    /** The least block of the tests' ships' plots, each ship 128 blocks along x from the one before. */
    private static final int PLOT_X = 20_480_000;
    private static final int PLOT_Y = 128;
    private static final int PLOT_Z = 20_480_000;
    /** A frame's budget no reading spends, in nanoseconds. */
    private static final long UNSPENT = Long.MAX_VALUE / 4;

    /** The shapes the tests' grids name blocks' shapes by, and a slab's name there. */
    private final BlockShapes shapes = new BlockShapes();
    private final int slab = shapes.nameOf(new byte[] {0, 0, 0, 16, 8, 16});
    private final ShipGrids grids = new ShipGrids(shapes);
    /** The tests' clock, in nanoseconds. */
    private long now;
    /** How many sections the level was asked for. */
    private int read;

    /** The tests' level, every section of which holds nothing that stops light. */
    private boolean read(int sectionX, int sectionY, int sectionZ, long[] bits, int[] tints, byte[] shapes) {
        read++;
        return false;
    }

    /** A ship whose blocks fill a box of that size, in blocks, from the least block of the {@code n}th plot. */
    private static Ship ship(UUID id, int n, int sizeX, int sizeY, int sizeZ) {
        int x = PLOT_X + n * 128;
        return new Ship(id, x + 1, PLOT_Y + 1, PLOT_Z + 1, x + sizeX, PLOT_Y + sizeY, PLOT_Z + sizeZ, new Matrix4d());
    }

    /** A frame needing the grids of those ships, with the budget unspent. */
    private void frame(Ship... needed) {
        grids.frame(List.of(needed), this::read, now + UNSPENT, () -> now);
    }

    @Test
    void aShipsGridIsMadeAsAFrameNeedsItAndReadWhole() {
        Ship ship = ship(UUID.randomUUID(), 0, 40, 12, 20);
        frame(ship);
        ShipGrid grid = grids.of(ship.id());
        assertNotNull(grid);
        assertEquals(grid.sections(), grid.sectionsRead());
        assertEquals(grid.sections(), read);
        assertEquals(1, grids.count());
        assertNull(grids.of(UUID.randomUUID()), "a ship no frame needed has none");
    }

    @Test
    void aShipsGridIsKeptHalfAMinuteAfterTheLastFrameThatNeededIt() {
        Ship ship = ship(UUID.randomUUID(), 0, 40, 12, 20);
        frame(ship);
        ShipGrid grid = grids.of(ship.id());
        now += KeptWhileNeeded.NANOS;
        frame();
        assertSame(grid, grids.of(ship.id()), "kept, and still read in turn");
        now += 1;
        frame();
        assertNull(grids.of(ship.id()));
    }

    @Test
    void aShipOutgrowingItsGridIsGivenANewOne() {
        UUID id = UUID.randomUUID();
        frame(ship(id, 0, 14, 14, 14));
        ShipGrid small = grids.of(id);
        frame(ship(id, 0, 14, 14, 14));
        assertSame(small, grids.of(id), "the same while it fits");
        frame(ship(id, 0, 60, 14, 14));
        assertNotSame(small, grids.of(id));
        assertTrue(grids.of(id).covers(PLOT_X + 1, PLOT_Y + 1, PLOT_Z + 1, PLOT_X + 60, PLOT_Y + 14, PLOT_Z + 14));
    }

    @Test
    void aShipTooLargeOrPastTheGridsBytesHasNone() {
        Ship huge = ship(UUID.randomUUID(), 0, 300, 126, 126);
        frame(huge);
        assertNull(grids.of(huge.id()), "past the sections one grid takes");
        List<Ship> largest = new ArrayList<>();
        for (int n = 1; n <= ShipGrids.MOST_BYTES / (ShipGrid.MOST_SECTIONS * Occupancy.SLOT_BYTES); n++) {
            largest.add(ship(UUID.randomUUID(), n, 126, 126, 126));
        }
        frame(largest.toArray(Ship[]::new));
        assertEquals(largest.size(), grids.count(), "as many of the largest as all grids together hold");
        Ship oneMore = ship(UUID.randomUUID(), 10, 14, 14, 14);
        frame(oneMore);
        assertNull(grids.of(oneMore.id()), "past the bytes all grids together hold");
    }

    @Test
    void theShapesTheGridsHoldCountInTheirBytesAndStopAtThem() {
        List<Ship> ships = new ArrayList<>();
        for (int n = 0; n < 7; n++) {
            ships.add(ship(UUID.randomUUID(), n, 126, 126, 126));
        }
        ships.add(ship(UUID.randomUUID(), 7, 126, 126, 110));
        frame(ships.toArray(Ship[]::new));
        long free = ShipGrids.MOST_BYTES - (7 * ShipGrid.MOST_SECTIONS + 8 * 8 * 7) * (long) Occupancy.SLOT_BYTES;
        for (int k = 0; k < free / Occupancy.SHAPE_BYTES + 2; k++) {
            grids.blockChanged(PLOT_X + 1 + 16 * k, PLOT_Y + 1, PLOT_Z + 1, false, slab);
        }
        ShipGrid first = grids.of(ships.get(0).id());
        assertEquals(free / Occupancy.SHAPE_BYTES, first.sectionsWithShapes(), "none past the bytes all grids hold");
        assertNull(first.shapesOf(PLOT_X + 1 + 16 * (int) (free / Occupancy.SHAPE_BYTES), PLOT_Y + 1, PLOT_Z + 1),
            "a section past them lets light through its slabs");
        Ship small = ship(UUID.randomUUID(), 9, 14, 14, 14);
        frame(small);
        assertNull(grids.of(small.id()), "a section's slot past the bytes the grids' slots and shapes hold");
    }

    @Test
    void blockChangesAndChunksReachTheGridHoldingThem() {
        Ship ship = ship(UUID.randomUUID(), 0, 40, 12, 20);
        frame(ship);
        ShipGrid grid = grids.of(ship.id());
        grids.blockChanged(PLOT_X + 3, PLOT_Y + 1, PLOT_Z + 3, true, BlockShapes.NONE);
        assertTrue(grid.stopsLight(PLOT_X + 3, PLOT_Y + 1, PLOT_Z + 3));
        grids.blockChanged(3, PLOT_Y + 1, 3, true, BlockShapes.NONE);
        assertFalse(grid.stopsLight(3, PLOT_Y + 1, 3), "a block in the world, far from the plot");
        grids.chunkChanged(PLOT_X >> 4, PLOT_Z >> 4);
        assertTrue(grid.sectionsRead() < grid.sections(), "the chunk's sections wait to be read again");
        assertTrue(grid.stopsLight(PLOT_X + 3, PLOT_Y + 1, PLOT_Z + 3), "their bits kept meanwhile");
        frame(ship);
        assertEquals(grid.sections(), grid.sectionsRead());
        assertFalse(grid.stopsLight(PLOT_X + 3, PLOT_Y + 1, PLOT_Z + 3), "read again from the level");
    }

    @Test
    void theGridsGoAsTheLevelChanges() {
        Ship ship = ship(UUID.randomUUID(), 0, 40, 12, 20);
        frame(ship);
        grids.clear();
        assertEquals(0, grids.count());
    }
}

package dev.luminel.render;

import dev.luminel.Luminel;
import dev.luminel.lights.Ship;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * The grids of the ships whose blocks may shadow a frame's lights ({@link ShipGrid}), each kept while frames need it
 * ({@link KeptWhileNeeded}), read in the budget the grid round the camera leaves, and made again should the ship's
 * blocks outgrow it. A ship too large for a grid, or for {@link #MOST_BYTES} in all, casts no shadow, logged once.
 */
public final class ShipGrids {
    /** The most bytes all ships' grids together hold, the shapes they hold among them: 2 MB, eight of the largest. */
    public static final long MOST_BYTES = 2L << 20;

    /** Each ship's grid, by its id. */
    private final Map<UUID, KeptWhileNeeded<ShipGrid>> kept = new LinkedHashMap<>();
    /** The ships too large for a grid, logged once each. */
    private final Set<UUID> refused = new HashSet<>();
    /** The shapes the grids name blocks' shapes by. */
    private final BlockShapes shapes;

    /** Grids naming blocks' shapes by {@code shapes}. */
    public ShipGrids(BlockShapes shapes) {
        this.shapes = shapes;
    }

    /**
     * Keeps the grids of the ships a frame's lights need, and reads every grid kept until {@code deadline} by
     * {@code clock}, at least a section of each that waits; drops those unneeded for {@link KeptWhileNeeded#NANOS}.
     */
    public void frame(Collection<Ship> needed, OcclusionGrid.Sections sections, long deadline, LongSupplier clock) {
        long now = clock.getAsLong();
        for (Ship ship : needed) {
            keep(ship, now);
        }
        Iterator<KeptWhileNeeded<ShipGrid>> grids = kept.values().iterator();
        while (grids.hasNext()) {
            ShipGrid grid = grids.next().at(now);
            if (grid == null) {
                grids.remove();
            } else {
                grid.update(sections, Math.max(deadline - clock.getAsLong(), 0), clock);
            }
        }
    }

    /** Notes that a frame needs a ship's grid, making it if there is none or the ship has outgrown it. */
    private void keep(Ship ship, long now) {
        KeptWhileNeeded<ShipGrid> grid = kept.computeIfAbsent(ship.id(), id -> new KeptWhileNeeded<>());
        if (grid.get() != null && !grid.get().covers(ship.minX(), ship.minY(), ship.minZ(), ship.maxX(), ship.maxY(),
            ship.maxZ())) {
            grid.drop();
        }
        if (grid.need(now, () -> made(ship)) == null) {
            kept.remove(ship.id());
            refuse(ship);
        }
    }

    /** A grid for the ship, or null where it would not fit beside those kept, within {@link #MOST_BYTES} in all. */
    private ShipGrid made(Ship ship) {
        long sections = ShipGrid.sectionsOver(ship.minX(), ship.minY(), ship.minZ(), ship.maxX(), ship.maxY(),
            ship.maxZ());
        if (sections * Occupancy.SLOT_BYTES + bytesKept() > MOST_BYTES) {
            return null;
        }
        return ShipGrid.over(ship.minX(), ship.minY(), ship.minZ(), ship.maxX(), ship.maxY(), ship.maxZ(), shapes,
            this::roomForShapes);
    }

    /** Whether another section's shapes fit beside every grid kept, within {@link #MOST_BYTES} in all. */
    private boolean roomForShapes() {
        return bytesKept() + Occupancy.SHAPE_BYTES <= MOST_BYTES;
    }

    /** How many bytes the grids kept hold together: their slots and the shapes they hold. */
    private long bytesKept() {
        long bytes = 0;
        for (KeptWhileNeeded<ShipGrid> grid : kept.values()) {
            ShipGrid held = grid.get();
            bytes += held == null ? 0 : (long) held.sections() * Occupancy.SLOT_BYTES
                + (long) held.sectionsWithShapes() * Occupancy.SHAPE_BYTES;
        }
        return bytes;
    }

    /** Logs, once for each ship, that it is too large for a grid, unless it has no blocks at all. */
    private void refuse(Ship ship) {
        boolean empty = ship.maxX() < ship.minX() || ship.maxY() < ship.minY() || ship.maxZ() < ship.minZ();
        if (!empty && refused.add(ship.id())) {
            Luminel.LOGGER.info("Sable's ship {} is too large for its blocks to cast shadows ({} by {} by {} blocks)",
                ship.id(), ship.maxX() - ship.minX() + 1, ship.maxY() - ship.minY() + 1, ship.maxZ() - ship.minZ() + 1);
        }
    }

    /** The grid kept for a ship, by its id, or null when it has none. */
    public ShipGrid of(UUID ship) {
        KeptWhileNeeded<ShipGrid> grid = kept.get(ship);
        return grid == null ? null : grid.get();
    }

    /** How many ships' grids are kept. */
    public int count() {
        return kept.size();
    }

    /** How many blocks that stop light the grids kept hold together, as read so far. */
    public int blocksStoppingLight() {
        int blocks = 0;
        for (KeptWhileNeeded<ShipGrid> grid : kept.values()) {
            blocks += grid.get().blocksStoppingLight();
        }
        return blocks;
    }

    /**
     * Notes a block's new state in every grid that holds it, by its block coordinates in the level: whether it stops
     * light, and its shape's name ({@link BlockShapes}).
     */
    public void blockChanged(int x, int y, int z, boolean stopsLight, int shape) {
        for (KeptWhileNeeded<ShipGrid> grid : kept.values()) {
            grid.get().set(x, y, z, stopsLight);
            grid.get().setShape(x, y, z, shape);
        }
    }

    /** Has a chunk's sections read again in every grid that holds them, as it arrives in the level or leaves it. */
    public void chunkChanged(int chunkX, int chunkZ) {
        for (KeptWhileNeeded<ShipGrid> grid : kept.values()) {
            grid.get().chunkChanged(chunkX, chunkZ);
        }
    }

    /** Drops every grid, as the level changes. */
    public void clear() {
        kept.clear();
    }
}

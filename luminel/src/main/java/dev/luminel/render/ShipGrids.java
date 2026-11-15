package dev.luminel.render;

import dev.luminel.Luminel;
import dev.luminel.backend.Ship;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * The grids of the ships whose blocks may shadow a frame's lights ({@link ShipGrid}), as the client keeps them: one is
 * made for a ship as the frame's lights first need it, kept while they do and half a minute after, read each frame
 * within the budget left once the grid round the camera is read, told of block changes and chunks arriving and
 * leaving, and made again should the ship's blocks outgrow it. A ship whose grid would take more than
 * {@link ShipGrid#MOST_SECTIONS} sections, or more than all grids together may hold, {@link #MOST_BYTES}, casts no
 * shadow, logged once for each ship.
 */
public final class ShipGrids {
    /** The most bytes all ships' grids together hold: 2 MB, eight of the largest. */
    public static final long MOST_BYTES = 2L << 20;
    /** How long a ship's grid is kept after the last frame whose lights needed it, in nanoseconds: half a minute. */
    static final long KEPT_NANOS = 30_000_000_000L;

    /** Each ship's grid, by its id, with when a frame last needed it. */
    private final Map<UUID, Kept> kept = new LinkedHashMap<>();
    /** The ships too large for a grid, logged once each. */
    private final Set<UUID> refused = new HashSet<>();

    /** A ship's grid as kept, and when a frame's lights last needed it, by the clock. */
    private static final class Kept {
        ShipGrid grid;
        long lastNeeded;
    }

    /**
     * Keeps the grids of the ships a frame's lights need, made where there is none or the ship's blocks have outgrown
     * it, and reads every grid kept from {@code sections} until {@code clock} (in nanoseconds) passes
     * {@code deadline}, at least a section of each that waits; drops those no frame has needed for half a minute.
     */
    public void frame(Collection<Ship> needed, OcclusionGrid.Sections sections, long deadline, LongSupplier clock) {
        long now = clock.getAsLong();
        for (Ship ship : needed) {
            keep(ship, now);
        }
        Iterator<Kept> grids = kept.values().iterator();
        while (grids.hasNext()) {
            Kept grid = grids.next();
            if (now - grid.lastNeeded > KEPT_NANOS) {
                grids.remove();
            } else {
                grid.grid.update(sections, Math.max(deadline - clock.getAsLong(), 0), clock);
            }
        }
    }

    /** Notes that a frame needs a ship's grid, making it if there is none or the ship has outgrown it. */
    private void keep(Ship ship, long now) {
        Kept grid = kept.get(ship.id());
        if (grid != null && grid.grid.covers(ship.minX(), ship.minY(), ship.minZ(), ship.maxX(), ship.maxY(),
            ship.maxZ())) {
            grid.lastNeeded = now;
            return;
        }
        kept.remove(ship.id());
        ShipGrid made = fits(ship) ? ShipGrid.over(ship.minX(), ship.minY(), ship.minZ(), ship.maxX(), ship.maxY(),
            ship.maxZ()) : null;
        if (made == null) {
            refuse(ship);
            return;
        }
        Kept fresh = new Kept();
        fresh.grid = made;
        fresh.lastNeeded = now;
        kept.put(ship.id(), fresh);
    }

    /** Whether a grid for the ship fits beside those kept, within {@link #MOST_BYTES} in all. */
    private boolean fits(Ship ship) {
        long sections = ShipGrid.sectionsOver(ship.minX(), ship.minY(), ship.minZ(), ship.maxX(), ship.maxY(),
            ship.maxZ());
        return (sections + sectionsKept()) * OcclusionGrid.SLOT_BYTES <= MOST_BYTES;
    }

    /** How many sections the grids kept hold together. */
    private long sectionsKept() {
        long sections = 0;
        for (Kept grid : kept.values()) {
            sections += grid.grid.sections();
        }
        return sections;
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
        Kept grid = kept.get(ship);
        return grid == null ? null : grid.grid;
    }

    /** How many ships' grids are kept. */
    public int count() {
        return kept.size();
    }

    /** How many blocks that stop light the grids kept hold together, as read so far. */
    public int blocksStoppingLight() {
        int blocks = 0;
        for (Kept grid : kept.values()) {
            blocks += grid.grid.blocksStoppingLight();
        }
        return blocks;
    }

    /** Notes a block's new state in every grid that holds it, by its block coordinates in the level. */
    public void blockChanged(int x, int y, int z, boolean stopsLight) {
        for (Kept grid : kept.values()) {
            grid.grid.set(x, y, z, stopsLight);
        }
    }

    /** Has a chunk's sections read again in every grid that holds them, as it arrives in the level or leaves it. */
    public void chunkChanged(int chunkX, int chunkZ) {
        for (Kept grid : kept.values()) {
            grid.grid.chunkChanged(chunkX, chunkZ);
        }
    }

    /** Drops every grid, as the level changes. */
    public void clear() {
        kept.clear();
    }
}

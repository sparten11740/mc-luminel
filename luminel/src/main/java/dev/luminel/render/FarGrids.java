package dev.luminel.render;

import dev.luminel.lights.DrawnLight;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * The blocks in the cone of each far light of a frame ({@link VisibilityVolume#far}), a grid a light, as the one round
 * the camera ends 48 blocks from it. Each is kept while its light is drawn and a while after
 * ({@link KeptWhileNeeded}).
 */
final class FarGrids {
    /**
     * The most far lights a frame given a grid, its first: about as many of the narrowest as find room for their
     * shadows.
     */
    private static final int MOST = 32;

    private final Map<DrawnLight, KeptWhileNeeded<OcclusionGrid>> kept = new IdentityHashMap<>();
    private final BlockShapes shapes;
    /** Fitted to each light in turn, for its box alone. */
    private final VisibilityVolume box = new VisibilityVolume();
    /** Which grid's turn it is to read a section again, of those with none waiting. */
    private int checked;

    /** Grids naming blocks' shapes by {@code shapes}. */
    FarGrids(BlockShapes shapes) {
        this.shapes = shapes;
    }

    /** Keeps the grids of a frame's first far lights over their cones, and reads those kept until {@code deadline}. */
    void frame(List<? extends DrawnLight> lights, OcclusionGrid.Sections sections, long deadline, LongSupplier clock) {
        long now = clock.getAsLong();
        int given = 0;
        for (DrawnLight light : lights) {
            if (VisibilityVolume.far(light) && given++ < MOST) {
                box.fit(light);
                kept.computeIfAbsent(light, unused -> new KeptWhileNeeded<>())
                    .need(now, () -> new OcclusionGrid(shapes)).cover(box);
            }
        }
        kept.values().removeIf(grid -> grid.at(now) == null || kept.size() > MOST && !grid.neededAt(now));
        checked = kept.isEmpty() ? 0 : (checked + 1) % kept.size();
        Iterator<KeptWhileNeeded<OcclusionGrid>> grids = kept.values().iterator();
        for (int at = 0; grids.hasNext(); at++) {
            OcclusionGrid grid = grids.next().get();
            if (grid.waiting() > 0 || at == checked) {
                grid.update(sections, Math.max(deadline - clock.getAsLong(), 0), clock);
            }
        }
    }

    /** A far light's grid once every section of it is read, else null, as for one past {@link #MOST}. */
    OcclusionGrid of(DrawnLight light) {
        KeptWhileNeeded<OcclusionGrid> grid = kept.get(light);
        return grid == null || grid.get().waiting() > 0 ? null : grid.get();
    }

    boolean isEmpty() {
        return kept.isEmpty();
    }

    /** Notes a block's new state in every grid that holds it. */
    void blockChanged(int x, int y, int z, boolean stopsLight, int tint, int shape) {
        for (KeptWhileNeeded<OcclusionGrid> grid : kept.values()) {
            grid.get().blockChanged(x, y, z, stopsLight, tint, shape);
        }
    }

    /** Has a chunk's sections read again as it arrives or leaves. */
    void chunkChanged(int chunkX, int chunkZ) {
        for (KeptWhileNeeded<OcclusionGrid> grid : kept.values()) {
            grid.get().chunkArrived(chunkX, chunkZ);
        }
    }

    /** Has every section read again, as the glass's tints changed. */
    void readAllAgain() {
        for (KeptWhileNeeded<OcclusionGrid> grid : kept.values()) {
            grid.get().readAllAgain();
        }
    }

    /** Drops every grid, as the level changes. */
    void clear() {
        kept.clear();
    }
}

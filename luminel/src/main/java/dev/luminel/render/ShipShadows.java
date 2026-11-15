package dev.luminel.render;

import dev.luminel.backend.DrawnLight;
import dev.luminel.backend.Ship;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Vector3d;

/**
 * Which of Sable's ships may shadow each of a frame's lights with shadows: a light aboard a ship ({@link
 * DrawnLight#ship}) that ship, and any other light the nearest of the ships near the camera whose box in the world
 * meets the box round its reach; one ship a light, and none for a light reaching no nearer the camera than shadows
 * do. The client keeps the grid of each ship named ({@link ShipGrids}), and a renderer drawing ships' shadows works
 * out each light's ship volume from it ({@link VisibilityVolumes}), at the light's place in the ship's frame
 * ({@link #worldToPlot}).
 */
public final class ShipShadows {
    /** The ships' grids the client keeps, which a light's ship volume is read from. */
    private final ShipGrids grids;
    /** Each light's ship this frame, by the light's object. */
    private final Map<DrawnLight, Ship> shipOf = new IdentityHashMap<>();
    /** The ships named this frame, by their ids, each once, and the view of them handed out. */
    private final Map<UUID, Ship> named = new LinkedHashMap<>();
    private final Collection<Ship> namedView = Collections.unmodifiableCollection(named.values());
    /** Each ship's transform from the world's blocks back to its plot's this frame, made as first asked for. */
    private final Map<Ship, Matrix4d> worldToPlot = new IdentityHashMap<>();
    /** The boxes the ships near the camera fill in the world this frame, a ship's least corner then its most. */
    private final List<double[]> boxes = new ArrayList<>();
    private final Vector3d corner = new Vector3d();

    /** Ships' shadows read from the grids the client keeps. */
    public ShipShadows(ShipGrids grids) {
        this.grids = grids;
    }

    /**
     * Names the ship that may shadow each of a frame's lights with shadows, seen from {@code camera}, of those aboard
     * and the ships near the camera ({@code near}, nearest first).
     */
    public void frame(List<Ship> near, List<? extends DrawnLight> lights, Vec3 camera) {
        clear();
        for (Ship ship : near) {
            boxes.add(worldBox(ship));
        }
        for (DrawnLight light : lights) {
            Ship ship = light.shadows() ? shipFor(light, near, camera) : null;
            if (ship != null) {
                shipOf.put(light, ship);
                named.putIfAbsent(ship.id(), ship);
            }
        }
    }

    /** Names no ship, for a frame drawing no ship's shadows. */
    public void clear() {
        shipOf.clear();
        named.clear();
        worldToPlot.clear();
        boxes.clear();
    }

    /** The ships named this frame, each once, whose grids the client keeps. */
    public Collection<Ship> ships() {
        return namedView;
    }

    /** The ship that may shadow a light this frame, or null for none. */
    public Ship of(DrawnLight light) {
        return shipOf.get(light);
    }

    /** The grid of a ship's blocks the client keeps, or null while it keeps none, as for a ship too large. */
    public ShipGrid grid(Ship ship) {
        return grids.of(ship.id());
    }

    /**
     * A ship's transform from the world's blocks back to its plot's this frame: its pose's inverse, in doubles, which
     * keep a plot block 20 million blocks out to a few billionths of a block.
     */
    public Matrix4dc worldToPlot(Ship ship) {
        return worldToPlot.computeIfAbsent(ship, unused -> new Matrix4d(ship.plotToWorld()).invertAffine());
    }

    /**
     * The ship that may shadow a light: none for a light reaching no nearer the camera than shadows; the one it lies
     * aboard; or the nearest ship near the camera whose box in the world meets the box round its reach.
     */
    private Ship shipFor(DrawnLight light, List<Ship> near, Vec3 camera) {
        if (VisibilityVolumes.distanceFrom(light, camera) - light.reach() > VisibilityVolumes.SHADOWS_REACH) {
            return null;
        }
        if (light.ship() != null) {
            return light.ship();
        }
        Ship nearest = null;
        double nearestDistance = Double.POSITIVE_INFINITY;
        for (int at = 0; at < near.size(); at++) {
            double distance = reachMeets(light, boxes.get(at)) ? distanceToMiddle(light, boxes.get(at))
                : Double.POSITIVE_INFINITY;
            if (distance < nearestDistance) {
                nearest = near.get(at);
                nearestDistance = distance;
            }
        }
        return nearest;
    }

    /**
     * The box a ship's blocks fill in the world this frame: the corners of the box of its blocks in its plot, from the
     * least block's corner to the far corner of the most, put where its pose draws them. Empty for a ship of no blocks.
     */
    private double[] worldBox(Ship ship) {
        double[] box = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY,
            Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};
        if (ship.maxX() < ship.minX() || ship.maxY() < ship.minY() || ship.maxZ() < ship.minZ()) {
            return box;
        }
        for (int at = 0; at < 8; at++) {
            ship.plotToWorld().transformPosition(corner.set((at & 1) == 0 ? ship.minX() : ship.maxX() + 1,
                (at & 2) == 0 ? ship.minY() : ship.maxY() + 1, (at & 4) == 0 ? ship.minZ() : ship.maxZ() + 1));
            box[0] = Math.min(box[0], corner.x);
            box[1] = Math.min(box[1], corner.y);
            box[2] = Math.min(box[2], corner.z);
            box[3] = Math.max(box[3], corner.x);
            box[4] = Math.max(box[4], corner.y);
            box[5] = Math.max(box[5], corner.z);
        }
        return box;
    }

    /** Whether the box round a light's reach meets a box in the world, its least corner then its most. */
    private static boolean reachMeets(DrawnLight light, double[] box) {
        float reach = light.reach();
        return Math.min(light.x1(), light.x2()) - reach <= box[3] && Math.max(light.x1(), light.x2()) + reach >= box[0]
            && Math.min(light.y1(), light.y2()) - reach <= box[4] && Math.max(light.y1(), light.y2()) + reach >= box[1]
            && Math.min(light.z1(), light.z2()) - reach <= box[5] && Math.max(light.z1(), light.z2()) + reach >= box[2];
    }

    /** How far the middle of a light's stretch is from a box in the world, in blocks: 0 inside it. */
    private static double distanceToMiddle(DrawnLight light, double[] box) {
        double x = (light.x1() + light.x2()) / 2;
        double y = (light.y1() + light.y2()) / 2;
        double z = (light.z1() + light.z2()) / 2;
        double dx = Math.max(Math.max(box[0] - x, x - box[3]), 0);
        double dy = Math.max(Math.max(box[1] - y, y - box[4]), 0);
        double dz = Math.max(Math.max(box[2] - z, z - box[5]), 0);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}

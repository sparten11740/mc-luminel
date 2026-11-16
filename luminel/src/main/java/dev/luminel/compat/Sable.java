package dev.luminel.compat;

import dev.luminel.Luminel;
import dev.luminel.lights.Ship;
import dev.luminel.lights.Ships;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.level.Level;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * The ships of Sable (github.com/ryanhcode/sable), asked of Sable by reflection so the library compiles without it and
 * runs without it. Sable keeps each ship's blocks in a plot of its own, far out in the client level (x and z from
 * 20,480,000 on), and draws them wherever the ship is; a light a mod places at a block of a ship's plot is drawn where
 * the ship shows that block ({@link Ships}). Each frame the ships near the camera are listed as well, nearest first,
 * each with the box of its blocks in its plot and where it is drawn, for the status and for their shadows.
 *
 * <p>It is asked through Sable's companion API, which Sable carries (mod id {@value #COMPANION_ID}), in the 1.x line
 * from 1.6, whose public names it keeps: {@code SableCompanion.INSTANCE} and its {@code getAllIntersecting},
 * {@code getContaining} and {@code isInPlotGrid}, and a ship's {@code renderPose}, {@code boundingBox} and
 * {@code getUniqueId}. The exact box of a ship's blocks is Sable's
 * own ({@code SubLevel.getPlot().getBoundingBox()}), read where it can be reached; otherwise the ship's box in the
 * world is turned back into its plot, a box that grows as the ship turns. A ship is placed by the pose Sable's renderer
 * draws it by, which puts a plot block at {@code position + R(orientation)(block - rotationPoint)} and leaves out the
 * pose's scale. Should any of it fail, Sable is off from then on, logged once: no ship is listed, and lights in a
 * plot are no longer drawn aboard.
 */
public final class Sable implements Ships {
    /** Sable's mod id, and its companion's, by which the loader says whether they are there. */
    public static final String MOD_ID = "sable";
    public static final String COMPANION_ID = "sablecompanion";
    /** The companion versions Luminel reads ships through: from 1.6, whose names it calls, up to 2. */
    static final int COMPANION_MAJOR = 1;
    static final int COMPANION_FIRST_MINOR = 6;
    /** How far from the camera ships are listed, in blocks: as far as shadows reach, 48, and the longest reach, 32. */
    public static final double NEAR_BLOCKS = 80;
    /** The most ships listed in a frame, the nearest. */
    public static final int MOST_NEAR = 8;
    /** How far a block's coordinate is shifted to give its chunk's: 16 blocks a chunk. */
    private static final int CHUNK_SHIFT = 4;
    /**
     * How far, in blocks, a corner of a ship's world box turned back into its plot may lie past a whole block and
     * still count as on it, for the rounding of the turn.
     */
    private static final double ON_BLOCK = 1e-6;
    /** The corners of a box, as each of Sable's boxes names them. */
    private static final String[] CORNERS = {"minX", "minY", "minZ", "maxX", "maxY", "maxZ"};

    /** Sable's version and its companion's, as the loader gives them, or null for a mod not loaded. */
    private final String version;
    private final String companionVersion;
    /** Whether ships are read: Sable and a companion Luminel reads installed, and nothing has failed yet. */
    private boolean on;
    /** Sable's calls, looked up as the first frame in a level asks for ships; null until then. */
    private Calls calls;
    /** The level the frame is drawn in, which every call names. */
    private Level level;
    /** The ships near the camera this frame, nearest first, and the view of them handed out. */
    private final List<Ship> near = new ArrayList<>();
    private final List<Ship> nearView = Collections.unmodifiableList(near);
    /** This frame's ships, by Sable's own object for each, so that each is read once a frame. */
    private final Map<Object, Ship> seen = new IdentityHashMap<>();

    /** A ship near the camera as it is first found, Sable's object for it and its distance in blocks. */
    private record Nearby(Object ship, double distance) {
    }

    Sable(String version, String companionVersion) {
        this.version = version;
        this.companionVersion = companionVersion;
        on = version != null && companionRead();
    }

    /** What the mod list says of Sable and its companion. */
    public static Sable of(InstalledMods mods) {
        return new Sable(mods.version(MOD_ID), mods.version(COMPANION_ID));
    }

    /** Whether ships are read: Sable is installed with a companion Luminel reads, and reading has not failed. */
    public boolean on() {
        return on;
    }

    /** Whether ships are read or why not, for the log. */
    public String describe() {
        if (version == null) {
            return "Sable absent";
        }
        if (!companionRead()) {
            return "Sable " + version + " with its companion " + companionVersion + " not read (Luminel reads ships"
                + " through companion " + COMPANION_MAJOR + "." + COMPANION_FIRST_MINOR + " up to "
                + (COMPANION_MAJOR + 1) + ")";
        }
        return "Sable " + version + " with its companion " + companionVersion + (on ? "" : ", off since reading its"
            + " ships failed");
    }

    /** Whether Luminel reads ships through the companion installed: from 1.6 up to 2. */
    private boolean companionRead() {
        return ModVersions.between(companionVersion, COMPANION_MAJOR, COMPANION_FIRST_MINOR, COMPANION_MAJOR + 1);
    }

    /**
     * Reads the ships for a frame drawn in {@code level} from the camera at {@code x}, {@code y}, {@code z} in world
     * blocks: forgets the last frame's, and lists those within {@link #NEAR_BLOCKS} of the camera, the
     * {@link #MOST_NEAR} nearest, nearest first.
     */
    public void frame(Level level, double x, double y, double z) {
        near.clear();
        seen.clear();
        this.level = level;
        if (!on || level == null) {
            return;
        }
        try {
            if (calls == null) {
                calls = Calls.find();
                Luminel.LOGGER.info("Sable's ships are read: lights placed in a ship's plot are drawn aboard it");
            }
            listNear(x, y, z);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            fail(e);
        }
    }

    /** Forgets the level and its ships, as the player leaves it; none is found until a frame is drawn in the next. */
    public void leaveLevel() {
        near.clear();
        seen.clear();
        level = null;
    }

    /** The ships within {@link #NEAR_BLOCKS} of the camera this frame, nearest first, at most {@link #MOST_NEAR}. */
    public List<Ship> near() {
        return nearView;
    }

    @Override
    public boolean inPlotGrid(double x, double z) {
        if (!on || calls == null || level == null) {
            return false;
        }
        try {
            return (Boolean) calls.inPlotGrid.invoke(calls.companion, level, chunk(x), chunk(z));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            fail(e);
            return false;
        }
    }

    @Override
    public Ship holding(double x, double z) {
        if (!on || calls == null || level == null) {
            return null;
        }
        try {
            Object ship = calls.containing.invoke(calls.companion, level, chunk(x), chunk(z));
            return calls.clientShip.isInstance(ship) ? shipOf(ship) : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            fail(e);
            return null;
        }
    }

    /** Lists the ships near the camera, nearest first, the nearest {@link #MOST_NEAR}. */
    private void listNear(double x, double y, double z) throws ReflectiveOperationException {
        Object box = calls.newWorldBox.newInstance(x - NEAR_BLOCKS, y - NEAR_BLOCKS, z - NEAR_BLOCKS,
            x + NEAR_BLOCKS, y + NEAR_BLOCKS, z + NEAR_BLOCKS);
        List<Nearby> found = new ArrayList<>();
        for (Object ship : (Iterable<?>) calls.intersecting.invoke(calls.companion, level, box)) {
            double distance = calls.clientShip.isInstance(ship) ? distanceToBox(x, y, z, worldBox(ship))
                : Double.POSITIVE_INFINITY;
            if (distance <= NEAR_BLOCKS) {
                found.add(new Nearby(ship, distance));
            }
        }
        found.sort(Comparator.comparingDouble(Nearby::distance));
        for (Nearby nearby : found.subList(0, Math.min(MOST_NEAR, found.size()))) {
            near.add(shipOf(nearby.ship()));
        }
    }

    /** A ship as this frame sees it, read from Sable's object for it once a frame. */
    private Ship shipOf(Object ship) throws ReflectiveOperationException {
        Ship known = seen.get(ship);
        if (known != null) {
            return known;
        }
        Object pose = calls.renderPose.invoke(ship);
        Matrix4d plotToWorld = plotToWorld((Vector3dc) calls.position.invoke(pose),
            (Quaterniondc) calls.orientation.invoke(pose), (Vector3dc) calls.rotationPoint.invoke(pose),
            new Matrix4d());
        int[] bounds = calls.plotBounds(ship);
        if (bounds == null) {
            bounds = plotBox(plotToWorld, worldBox(ship));
        }
        Ship read = new Ship((UUID) calls.uniqueId.invoke(ship), bounds[0], bounds[1], bounds[2], bounds[3], bounds[4],
            bounds[5], plotToWorld);
        seen.put(ship, read);
        return read;
    }

    /** A ship's box in the world, as its companion gives it: its least corner's x, y and z, then its most's. */
    private double[] worldBox(Object ship) throws ReflectiveOperationException {
        Object box = calls.boundingBox.invoke(ship);
        double[] corners = new double[CORNERS.length];
        for (int at = 0; at < CORNERS.length; at++) {
            corners[at] = (Double) calls.worldCorners[at].invoke(box);
        }
        return corners;
    }

    /** Turns Sable off for good, the first time with the failure logged, and forgets the frame's ships. */
    private void fail(Throwable failure) {
        if (on) {
            on = false;
            Luminel.LOGGER.warn("Sable's ships could not be read; none is listed from now on, and lights placed in a"
                + " ship's plot are no longer drawn aboard it", failure);
        }
        near.clear();
        seen.clear();
    }

    /** The chunk a coordinate in world blocks falls in. */
    private static int chunk(double coordinate) {
        return (int) Math.floor(coordinate) >> CHUNK_SHIFT;
    }

    /**
     * Writes into {@code into}, and gives, the transform from a ship's plot blocks to the world's by its pose, as
     * Sable's renderer places them: a block goes to {@code position + R(orientation)(block - rotationPoint)}.
     */
    static Matrix4d plotToWorld(Vector3dc position, Quaterniondc orientation, Vector3dc rotationPoint, Matrix4d into) {
        return into.translation(position).rotate(orientation)
            .translate(-rotationPoint.x(), -rotationPoint.y(), -rotationPoint.z());
    }

    /**
     * The blocks of a ship's plot a world box covers, turned back into the plot by its transform: the least block's
     * x, y and z and the most's, inclusive, of the box round the world box's corners there. The box is given as its
     * least corner's x, y and z, then its most's, which Sable puts at the far faces of the ship's blocks.
     */
    static int[] plotBox(Matrix4dc plotToWorld, double[] worldBox) {
        Matrix4d worldToPlot = new Matrix4d(plotToWorld).invertAffine();
        Vector3d corner = new Vector3d();
        Vector3d least = new Vector3d(Double.POSITIVE_INFINITY);
        Vector3d most = new Vector3d(Double.NEGATIVE_INFINITY);
        for (int at = 0; at < 8; at++) {
            worldToPlot.transformPosition(corner.set(worldBox[(at & 1) * 3], worldBox[1 + (at >> 1 & 1) * 3],
                worldBox[2 + (at >> 2) * 3]));
            least.min(corner);
            most.max(corner);
        }
        return new int[] {(int) Math.floor(least.x + ON_BLOCK), (int) Math.floor(least.y + ON_BLOCK),
            (int) Math.floor(least.z + ON_BLOCK), (int) Math.ceil(most.x - ON_BLOCK) - 1,
            (int) Math.ceil(most.y - ON_BLOCK) - 1, (int) Math.ceil(most.z - ON_BLOCK) - 1};
    }

    /** How far a point is from a box given as its least corner's x, y and z, then its most's, in blocks: 0 inside. */
    static double distanceToBox(double x, double y, double z, double[] box) {
        double dx = Math.max(Math.max(box[0] - x, x - box[3]), 0);
        double dy = Math.max(Math.max(box[1] - y, y - box[4]), 0);
        double dz = Math.max(Math.max(box[2] - z, z - box[5]), 0);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * Sable's calls, looked up once by their public names: the companion's, which must all be there, and the exact
     * box of a ship's blocks, Sable's own, which may not be.
     */
    private static final class Calls {
        private static final String COMPANION = "dev.ryanhcode.sable.companion.SableCompanion";
        private static final String SHIP = "dev.ryanhcode.sable.companion.SubLevelAccess";
        private static final String CLIENT_SHIP = "dev.ryanhcode.sable.companion.ClientSubLevelAccess";
        private static final String POSE = "dev.ryanhcode.sable.companion.math.Pose3dc";
        private static final String WORLD_BOX = "dev.ryanhcode.sable.companion.math.BoundingBox3dc";
        private static final String NEW_WORLD_BOX = "dev.ryanhcode.sable.companion.math.BoundingBox3d";
        private static final String SUB_LEVEL = "dev.ryanhcode.sable.sublevel.SubLevel";
        private static final String PLOT = "dev.ryanhcode.sable.sublevel.plot.LevelPlot";
        private static final String PLOT_BOX = "dev.ryanhcode.sable.companion.math.BoundingBox3ic";

        /** The companion, and its calls: its own, a ship's, its world box's, a new world box, and a pose's. */
        final Object companion;
        final Method intersecting;
        final Method containing;
        final Method inPlotGrid;
        final Class<?> clientShip;
        final Method renderPose;
        final Method uniqueId;
        final Method boundingBox;
        final Method[] worldCorners = new Method[CORNERS.length];
        final Constructor<?> newWorldBox;
        final Method position;
        final Method orientation;
        final Method rotationPoint;
        /** A ship's plot, the plot's box, and that box's corners; all null where Sable's own could not be reached. */
        private Method plot;
        private Method plotBox;
        private final Method[] plotCorners = new Method[CORNERS.length];

        private Calls() throws ReflectiveOperationException {
            Class<?> companionClass = Class.forName(COMPANION);
            companion = companionClass.getField("INSTANCE").get(null);
            Class<?> worldBox = Class.forName(WORLD_BOX);
            intersecting = companionClass.getMethod("getAllIntersecting", Level.class, worldBox);
            containing = companionClass.getMethod("getContaining", Level.class, int.class, int.class);
            inPlotGrid = companionClass.getMethod("isInPlotGrid", Level.class, int.class, int.class);
            Class<?> ship = Class.forName(SHIP);
            clientShip = Class.forName(CLIENT_SHIP);
            renderPose = clientShip.getMethod("renderPose");
            uniqueId = ship.getMethod("getUniqueId");
            boundingBox = ship.getMethod("boundingBox");
            for (int at = 0; at < CORNERS.length; at++) {
                worldCorners[at] = worldBox.getMethod(CORNERS[at]);
            }
            newWorldBox = Class.forName(NEW_WORLD_BOX).getConstructor(double.class, double.class, double.class,
                double.class, double.class, double.class);
            Class<?> pose = Class.forName(POSE);
            position = pose.getMethod("position");
            orientation = pose.getMethod("orientation");
            rotationPoint = pose.getMethod("rotationPoint");
        }

        /** Looks Sable's calls up, the exact box of a ship's blocks too where Sable's own classes have it. */
        static Calls find() throws ReflectiveOperationException {
            Calls calls = new Calls();
            try {
                calls.plot = Class.forName(SUB_LEVEL).getMethod("getPlot");
                calls.plotBox = Class.forName(PLOT).getMethod("getBoundingBox");
                Class<?> box = Class.forName(PLOT_BOX);
                for (int at = 0; at < CORNERS.length; at++) {
                    calls.plotCorners[at] = box.getMethod(CORNERS[at]);
                }
            } catch (ReflectiveOperationException | LinkageError e) {
                calls.plot = null;
                Luminel.LOGGER.info("Sable's exact ship bounds could not be reached; each ship's box in the world is"
                    + " turned back into its plot instead ({})", e.toString());
            }
            return calls;
        }

        /**
         * The exact box of a ship's blocks in its plot, inclusive, as Sable keeps it: the least block's x, y and z
         * and the most's; null where Sable's own classes could not be reached, or the ship is not one of theirs.
         */
        int[] plotBounds(Object ship) throws ReflectiveOperationException {
            if (plot == null || !plot.getDeclaringClass().isInstance(ship)) {
                return null;
            }
            Object box = plotBox.invoke(plot.invoke(ship));
            int[] bounds = new int[CORNERS.length];
            for (int at = 0; at < CORNERS.length; at++) {
                bounds[at] = (Integer) plotCorners[at].invoke(box);
            }
            return bounds;
        }
    }
}

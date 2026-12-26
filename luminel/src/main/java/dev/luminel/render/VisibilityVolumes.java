package dev.luminel.render;

import dev.luminel.lights.DrawnLight;
import dev.luminel.lights.RecentCost;
import dev.luminel.lights.Ship;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;

/**
 * The visibility volumes of the lights with shadows ({@link VisibilityVolume}), kept in one texture for the light
 * shader: worked out by the {@link Workers} from copies of the grids the render thread takes, again only as a light
 * moves or a block in its box changes, and kept a while after its light stops being drawn. A light waiting for its
 * first volume is not shown, so it never shines through a wall; a light one of Sable's ships may shadow gets a second
 * volume in the ship's frame ({@link ShipShadows}), which a light aboard waits for too. A light is known by its object,
 * which the registry keeps the same from frame to frame, and a light placed just as another is or was lately takes a
 * copy of that one's volume ({@link Fitting}).
 *
 * <p>Each volume shows the one last worked out while the next is worked out into a spare, so the render thread never
 * reads what a worker writes; work that no longer serves its light ({@link VisibilityVolume#servesLate}) is given up
 * and dropped. The jobs are handed over in the order the volumes are due ({@link Kept#tier}), then the nearest first,
 * at most as many as the workers may have in hand.
 *
 * <p>The first {@link ShadowMask#LIGHTS} lights reaching round the camera each hold a plane of the mask
 * ({@link ShadowMask}), marked from the light's volume once that has stood half a second, by a worker in a copy of the
 * mask that then takes its place, so that a pixel reads only the lights that may be shadowed where it lies. A plane not
 * marked yet, or of a light a ship may shadow, counts as shadowed everywhere.
 */
public final class VisibilityVolumes implements LightBlocks.ShadowEntries {
    /** A light's entry in the shadows' uniform block: two vec4s and an ivec4. */
    public static final int ENTRY_BYTES = 48;
    /** The shadows' uniform block, room for {@link LightBlocks#MAX_LIGHTS}. */
    public static final int BLOCK_BYTES = ENTRY_BYTES * LightBlocks.MAX_LIGHTS;
    /** The most lights a frame given a ship's shadows, the nearest, as the shader's MAX_SHIP_SHADOWS. */
    public static final int MOST_SHIP_ENTRIES = 128;
    /** A light's entry in the ships' shadows' uniform block: five vec4s and an ivec4. */
    public static final int SHIP_ENTRY_BYTES = 96;
    /** The ships' shadows' uniform block, room for {@link #MOST_SHIP_ENTRIES}: 12 KB. */
    public static final int SHIP_BLOCK_BYTES = SHIP_ENTRY_BYTES * MOST_SHIP_ENTRIES;
    /**
     * How far past a clear cell's middle, in cells, a place still counts as within the clear box: an 8-bit filter gives
     * the cell beyond nothing there, and the eight read apart a 256th at most, so a float's rounding past a middle
     * leaves the place clear.
     */
    static final float NO_SHARE = 1F / 256;
    /**
     * How far past its outer cell's middle, in cells, the clear box holds places on a side whose next layer stops light
     * wholly ({@link VisibilityVolume#solidSides}): short of that layer's middle by a quarter and two of the filter's
     * 8-bit steps, so a place there weighs the clear cells at least a quarter along each axis, 1/64 across all three,
     * the least the shader counts as open (LUMINEL_VOLUME_LEAST_OPEN), and reads them alone, whole. The places read
     * half a block off those blocks' faces lie well within.
     */
    static final float SOLID_REACH = 1F - (0.25F + 2F / 256);
    /** A clear box's corner far enough out to hold every place, or none. */
    static final float EVERYWHERE = 1e30F;
    /** How far a light may move, in blocks, before its volume is worked out again. */
    static final double MOVE_TOLERANCE = 1.0 / 8;
    /** The most volumes kept for lights not drawn this frame, the longest unseen forgotten first. */
    static final int MOST_UNSEEN = LightBlocks.MAX_LIGHTS;
    /** Where the shader has faded shadows out, in blocks from the camera: a light reaching no nearer needs none. */
    static final double SHADOWS_REACH = 48;
    /** What a box's place from the camera's block is shifted by to fit ten bits an axis. */
    static final int ORIGIN_BIAS = 512;
    private static final int ORIGIN_BITS = 10;
    /** The bit of an entry's place that says its volume holds a color a cell ({@link VisibilityVolume#colored}). */
    static final int COLORED = 1 << 3 * ORIGIN_BITS;
    /** The bit of an entry's place that says its volume is partial ({@link VisibilityVolume#partial}). */
    static final int PARTIAL = COLORED << 1;
    /** How far each byte of an entry's packed sizes and cells is shifted, and a byte's bits. */
    private static final int BYTE_BITS = 8;
    private static final int BYTE_MASK = 0xFF;
    /** How far a rectangle's y is shifted in its place. */
    private static final int HALF_BITS = 16;
    /** How many frames the report averages the CPU's time over. */
    private static final int TIMED_FRAMES = 64;
    /** The rows of a ship entry's matrix: x, y and z of a cell. */
    private static final int MATRIX_ROWS = 3;

    /**
     * How long a volume must have stood as it is before the mask's plane is marked from it, in nanoseconds, so that
     * a light on the move, its volume worked out again every few frames, costs no plane each time.
     */
    static final long RESTED_NANOS = 500_000_000L;
    /**
     * How long since a volume was last worked out it keeps a spare to work its next into, in nanoseconds: a light
     * moving works its volume out again each eighth of a block, and one at rest needs none; and how long a light not
     * drawn keeps the work under way on its volume.
     */
    static final long SPARE_KEPT_NANOS = 2_000_000_000L;
    /** What a plane of the mask was marked from: nothing yet, or a light that shows no shadow anywhere. */
    private static final long UNMARKED = -1;
    private static final long NO_SHADOW = 0;

    /** The clock the volumes' rest and age are kept by, in nanoseconds. */
    private final LongSupplier clock;
    /** The workers the jobs are handed to. */
    private Workers workers;
    private final Map<DrawnLight, Held> held = new IdentityHashMap<>();
    /** The world volume last worked out or taken on at each fitting, which a light placed there takes a copy of. */
    private final Map<Fitting, Kept> byFitting = new HashMap<>();
    /** The jobs handed over and not yet taken back, and how many have been handed over, which orders them in a rank. */
    private final List<VolumeJob> inHand = new ArrayList<>();
    private long handed;
    private final VisibilityAtlas atlas = new VisibilityAtlas();
    private final List<Kept> due = new ArrayList<>();
    /** The lights given a ship entry this frame, in the entries' order. */
    private final List<Held> shipEntries = new ArrayList<>();
    /** The volumes kept of lights not drawn this frame, gathered each frame. */
    private final List<Held> unseen = new ArrayList<>();
    private final RecentCost cost = new RecentCost(TIMED_FRAMES);
    /**
     * The mask of the lights that may be shadowed at each block round the camera, and the lights holding its planes:
     * the first of those reaching round the camera, which {@link #order} has written first, each in its plane's
     * place, with the volume each plane was marked from.
     */
    private ShadowMask mask = new ShadowMask();
    /** The mask a worker marks next, a copy of the one shown, which takes its place once marked; and its job. */
    private ShadowMask marking = new ShadowMask();
    private MaskJob maskJob;
    /** The arrays a mask job spreads its marks through, handed from one to the next. */
    private byte[][] maskScratch = new byte[2][0];
    private final DrawnLight[] planes = new DrawnLight[ShadowMask.LIGHTS];
    private final long[] markedFrom = new long[ShadowMask.LIGHTS];
    /** Where in the frame's lights each plane's light is, and the lights round the camera holding no plane. */
    private final int[] planeIndex = new int[ShadowMask.LIGHTS];
    private final int[] otherIndex = new int[LightBlocks.MAX_LIGHTS];
    private int planeCount;
    /** The planes that say this frame where their lights may be shadowed, a bit each. */
    private int planesValid;
    /** The mask's place in the texture, or -1 while it has none, and whether it waits to be uploaded. */
    private int maskPlace = -1;
    private boolean maskUpload;
    private final RecentCost maskCost = new RecentCost(TIMED_FRAMES);
    /** A ship entry's matrix on its way to the block. */
    private final Matrix4d toCells = new Matrix4d();
    private OcclusionGrid grid;
    /** The grids of the frame's far lights, or null for a frame that has none to draw. */
    private FarGrids far;
    /** The ships that may shadow the frame's lights, or null for a frame drawing no ship's shadows. */
    private ShipShadows ships;
    /** The block the frame's camera is in, which the entries' places are counted from. */
    private int cameraX;
    private int cameraY;
    private int cameraZ;
    private long frame;
    /** When the frame being brought up to date began, by the clock. */
    private long frameStart;
    /** How many volumes have been worked out, and taken on from another, and both, which numbers each. */
    private long made;
    private long reused;
    private long versions;
    /** How many times every volume was given up for good, as the grid was replaced or left, so its jobs are dropped. */
    private long cleared;
    /** The volumes noted this frame as due or under way, and of those how many found the workers' hands full. */
    private final List<Kept> noted = new ArrayList<>();
    private int unhanded;
    /** How many volumes the last frame left due: those under way on a worker, and those waiting for one. */
    private int atWork;
    /** Whether an entry written this frame names a partial volume. */
    private boolean partialWritten;
    /** Whether an entry written this frame names a volume whose cells keep side shares. */
    private boolean wrappingWritten;
    /** Whether an entry written this frame names a colored volume, or a ship entry, or is a far light's. */
    private boolean coloredWritten;
    private boolean shipEntryWritten;
    private boolean farWritten;
    /**
     * Whether a clear box reaches into the whole layers of solid blocks beside it, as players have it, or stops at its
     * clear cells' middles, as the play tests hold it to see the two draw alike.
     */
    private boolean intoSolid = true;

    /** Volumes worked out by the client's workers, kept by the system's clock. */
    public VisibilityVolumes() {
        this(System::nanoTime, Workers.shared());
    }

    /** Volumes worked out at once, as handed over, kept by {@code clock}, in nanoseconds. */
    VisibilityVolumes(LongSupplier clock) {
        this(clock, Workers.inline(Integer.MAX_VALUE));
    }

    /** Volumes worked out by those workers, kept by {@code clock}, in nanoseconds. */
    VisibilityVolumes(LongSupplier clock, Workers workers) {
        this.clock = clock;
        this.workers = workers;
    }

    /**
     * Has the client's workers work out the volumes and mark the mask, or the render thread at once as they are
     * handed over, as the play tests hold it to compare pictures; work in hand goes on where it is.
     */
    public void onWorkers(boolean on) {
        workers = on ? Workers.shared() : Workers.inline(Integer.MAX_VALUE);
    }

    /**
     * Where a world volume is fitted, its light's ends and facing to the eighth of a block, its reach, and whether it
     * shines from before its facing, all its work hangs on besides the blocks: what a light placed just as another
     * finds that one's volume by.
     */
    private record Fitting(int x1, int y1, int z1, int x2, int y2, int z2, int facingX, int facingY, int facingZ,
        float reach, boolean lifted) {
        static Fitting of(DrawnLight light) {
            return new Fitting(eighths(light.x1()), eighths(light.y1()), eighths(light.z1()), eighths(light.x2()),
                eighths(light.y2()), eighths(light.z2()), eighths(light.facingX()), eighths(light.facingY()),
                eighths(light.facingZ()), light.reach(), light.hasFacing());
        }

        static Fitting of(VisibilityVolume volume) {
            double[] ends = volume.ends;
            double[] facing = volume.facing;
            return new Fitting(eighths(ends[0]), eighths(ends[1]), eighths(ends[2]), eighths(ends[3]),
                eighths(ends[4]), eighths(ends[5]), eighths(facing[0]), eighths(facing[1]), eighths(facing[2]),
                volume.reach, volume.lifted());
        }

        private static int eighths(double blocks) {
            return (int) Math.round(blocks / MOVE_TOLERANCE);
        }
    }

    /** Takes a rectangle of the texture to upload: its place, size and texels, its rows one after another. */
    public interface Upload {
        void rectangle(int x, int y, int width, int height, ByteBuffer texels);
    }

    /**
     * A volume as the shader sees it: its rectangle's place ({@code x | y << 16}) and size, its box's least block, size
     * in cells and slices a row, its clear box's corners packed a byte an axis, and whether it holds a color a cell
     * and whether it is partial.
     */
    private record Shown(int place, int width, int height, int leastX, int leastY, int leastZ, int sizeX, int sizeY,
        int sizeZ, int columns, int clearLeast, int clearMost, int solidSides, boolean colored, boolean partial,
        boolean wrapping) {
        /** The same volume at another place in the texture. */
        Shown at(int moved) {
            return new Shown(moved, width, height, leastX, leastY, leastZ, sizeX, sizeY, sizeZ, columns, clearLeast,
                clearMost, solidSides, colored, partial, wrapping);
        }

        /** Its size in cells, a byte an axis, with its slices a row in the top byte, as an entry packs them. */
        int packedSize() {
            return sizeX | sizeY << BYTE_BITS | sizeZ << 2 * BYTE_BITS | columns << 3 * BYTE_BITS;
        }
    }

    /**
     * One of a light's volumes as kept, in the world or in a ship's frame: the one last worked out, the job working out
     * the next, the one shown, if any, and what it is read from.
     */
    private static final class Kept {
        /** The light it is for, whose distance orders the work. */
        final Held owner;
        /** Whether it is a ship volume rather than the light's volume in the world. */
        final boolean inShip;
        /** This frame's grid to read, and the light at its place there. */
        Occupancy grid;
        DrawnLight light;
        /**
         * The volume last worked out or taken on, whose texels are shown or wait for a place, or one fitted to a
         * light too large to work out; null before any. The render thread reads it, and jobs only read it.
         */
        VisibilityVolume done;
        /** The volume the next work goes into, kept until the volume rests; null for one made anew. */
        VisibilityVolume spare;
        /** The job working on its next volume, or null; none is handed over while one is in hand. */
        VolumeJob job;
        /** The grid the volume last worked out was read from. */
        Occupancy readFrom;
        /** Whether its light is forgotten, so its job's result is dropped. */
        boolean forgotten;
        Shown shown;
        /** The volume worked out that found no room in the texture, placed once there is; null for none. */
        Shown homeless;
        /** Whether it has none to show: too large to work out, or no room in the texture. */
        boolean unshadowed;
        /** Whether the shown volume waits to be uploaded. */
        boolean upload;
        /** Which volume worked out it holds, counted over all from 1, and when it was done, by the clock. */
        long version;
        long doneNanos;

        Kept(Held owner, boolean inShip) {
            this.owner = owner;
            this.inShip = inShip;
        }

        /**
         * Whether it is due to be looked at: out of date, waiting for a place, or one whose grid has changed since,
         * where a block in its box may have.
         */
        boolean due() {
            return outOfDate() || homeless != null || mayBeStale();
        }

        /** Whether it is to be worked on whatever its blocks: never worked out, moved, or another grid's. */
        boolean outOfDate() {
            return done == null || !done.fits(light, MOVE_TOLERANCE) || done.lifted() != light.hasFacing()
                || readFrom != grid;
        }

        /** Whether the volume it has, shown or waiting for a place, may be stale, its grid changed since. */
        boolean mayBeStale() {
            return kept() != null && done.mayBeStale(grid);
        }

        /**
         * Where its work ranks: a volume missing before one shown, so that no light on the move keeps another from its
         * first, of each a far light's last, and of those alike a ship's volume of a light in the world first.
         */
        int tier() {
            return (lights() ? 4 : 0) + (VisibilityVolume.far(light) ? 2 : 0) + (!inShip || owner.aboard ? 1 : 0);
        }

        /** Whether its light shines by the volume shown: a far one only once that holds its cone alone. */
        boolean lights() {
            return shown != null && (!VisibilityVolume.far(light) || done.holdsConeAlone());
        }

        /** The volume to work into, the spare taken or one made anew. */
        VisibilityVolume takeSpare() {
            VisibilityVolume taken = spare != null ? spare : new VisibilityVolume();
            spare = null;
            return taken;
        }

        /** Keeps a volume no longer worked into or shown as the spare, unless a job still reads it. */
        void keepSpare(VisibilityVolume volume) {
            spare = volume == null || volume.readers > 0 ? null : volume;
        }

        /** The volume last worked out, if it has it still and read it from that grid, or null. */
        VisibilityVolume lastOf(Occupancy read) {
            return kept() != null && readFrom == read ? done : null;
        }

        /** The volume it has, shown or waiting for a place, or null. */
        Shown kept() {
            return shown != null ? shown : homeless;
        }
    }

    /** The kind of work a job does on a volume. */
    private enum Work {
        /** Works it out from the blocks. */
        WORK,
        /** Looks whether the blocks in the box of the volume last worked out changed, and if so works it out anew. */
        CHECK,
        /** Takes on another light's volume, fitted the same. */
        COPY
    }

    /**
     * A job on one of a light's volumes for a worker, into a volume of its own that nothing else reads or writes until
     * it is taken back: fitted on the render thread, then worked out from a copy of the grid, checked against it, or
     * taken on from a volume it only reads. Given up as soon as asked, it is dropped once taken back.
     */
    private static final class VolumeJob implements Workers.Job {
        final Kept kept;
        final Work work;
        /** The volume worked into, fitted on the render thread, whose fitting the worker leaves as it is. */
        final VisibilityVolume into;
        /** The volume checked against or copied, which a job only reads; null to work out afresh. */
        final VisibilityVolume from;
        /** The copy of the grid's blocks the work reads, null for a copy, and the grid it was taken from. */
        final OccupancyView blocks;
        final Occupancy grid;
        final boolean lifted;
        /** For a copy, when the volume copied was worked out and found as it is, as it was handed over. */
        final long fromDone;
        final long fromMark;
        /** How every volume stood as it was handed over, so it is dropped once that is given up. */
        final long cleared;
        /** Its rank: by its volume's ({@link Kept#tier}), then by distance, then as handed over. */
        final int tier;
        final double distance;
        final long order;
        volatile boolean givenUp;
        /** Whether it has finished, written last, so what it wrote before is seen by whoever reads this true. */
        volatile boolean finished;
        /** Whether it left a volume worked out or taken on in {@link #into}, and anything it threw. */
        boolean worked;
        Throwable failure;

        /**
         * A job on a volume due ({@code kept}), into a volume fitted to its light, from a volume to check or copy, of
         * which a copy was worked out when {@code fromDone} said, or from a copy of the grid's blocks.
         */
        VolumeJob(Kept kept, Work work, VisibilityVolume into, VisibilityVolume from, long fromDone,
            OccupancyView blocks, long cleared, long order) {
            this.kept = kept;
            this.work = work;
            this.into = into;
            this.from = from;
            this.fromDone = fromDone;
            this.blocks = blocks;
            this.cleared = cleared;
            this.order = order;
            grid = kept.grid;
            lifted = kept.light.hasFacing();
            fromMark = from == null ? 0 : from.gridMark;
            tier = kept.tier();
            distance = kept.owner.distance;
        }

        @Override
        public void run() {
            try {
                worked = work == Work.COPY ? copy() : !givenUp && (work == Work.WORK || from.blocksChanged(blocks))
                    && workOut();
            } catch (RuntimeException | Error thrown) {
                failure = thrown;
            } finally {
                finished = true;
            }
        }

        private boolean copy() {
            into.copyFrom(from);
            return true;
        }

        private boolean workOut() {
            into.begin(blocks, lifted);
            return into.advance(() -> givenUp);
        }

        /**
         * Whether its result still serves its volume, by the fitting of the volume it works into or, for a copy, of the
         * one it copies, which no job writes: the same light, read from the same grid.
         */
        boolean stillFor(Kept k) {
            VisibilityVolume fitted = work == Work.COPY ? from : into;
            return !k.forgotten && k.grid == grid && lifted == k.light.hasFacing()
                && (fitted.fits(k.light, MOVE_TOLERANCE) || fitted.servesLate(k.light, k.lastOf(grid)));
        }

        /**
         * Whether the volume finished may be shown: as the first of its light's reach only where it sees the light, so
         * that none shines through a wall it went behind.
         */
        boolean mayShow(Kept k) {
            VisibilityVolume last = k.lastOf(grid);
            return last != null && last.reach == into.reach || into.fits(k.light, MOVE_TOLERANCE)
                || into.sees(k.light);
        }

        @Override
        public int compareTo(Workers.Job other) {
            if (!(other instanceof VolumeJob job)) {
                return 1;
            }
            int byTier = Integer.compare(tier, job.tier);
            int byDistance = Double.compare(distance, job.distance);
            return byTier != 0 ? byTier : byDistance != 0 ? byDistance : Long.compare(order, job.order);
        }
    }

    /**
     * A job marking the mask's planes due for a worker: in a copy of the mask shown, each plane emptied and marked
     * from the volume its light shows, which it only reads; the copy takes the mask's place once taken back.
     */
    private static final class MaskJob implements Workers.Job {
        final ShadowMask into;
        final int[] planes;
        final DrawnLight[] lights;
        final long[] marks;
        /** The volume each plane is marked from, null for a light showing no shadow. */
        final VisibilityVolume[] volumes;
        final long cleared;
        /** Two arrays at least as long as the largest volume's cells, as handed over and grown, kept for the next. */
        byte[][] scratch;
        volatile boolean finished;
        Throwable failure;

        MaskJob(ShadowMask into, int count, long cleared, byte[][] scratch) {
            this.into = into;
            planes = new int[count];
            lights = new DrawnLight[count];
            marks = new long[count];
            volumes = new VisibilityVolume[count];
            this.cleared = cleared;
            this.scratch = scratch;
        }

        @Override
        public void run() {
            try {
                for (int at = 0; at < planes.length; at++) {
                    into.clear(planes[at]);
                    scratch = markFrom(volumes[at], planes[at], scratch);
                }
            } catch (RuntimeException | Error thrown) {
                failure = thrown;
            } finally {
                finished = true;
            }
        }

        /** Marks a plane from a volume, if any, in scratch arrays at least its cells long; the arrays kept. */
        private byte[][] markFrom(VisibilityVolume volume, int plane, byte[][] scratch) {
            if (volume == null) {
                return scratch;
            }
            byte[][] room = scratch[0].length < volume.cells()
                ? new byte[][] {new byte[volume.cells()], new byte[volume.cells()]} : scratch;
            volume.markShadowed(into, plane, room);
            return room;
        }

        /** The mask's job runs before every volume's, as its planes stand for lights already shown. */
        @Override
        public int compareTo(Workers.Job other) {
            return other instanceof MaskJob ? 0 : -1;
        }
    }

    /** A light's volumes as kept, and how the light stands. */
    private static final class Held {
        final Kept world = new Kept(this, false);
        final Kept ship = new Kept(this, true);
        /** The light at its place in its ship's frame, for a light in the world. */
        final ShipPlace place = new ShipPlace();
        DrawnLight light;
        /** The ship that may shadow it this frame, or null, and the ship its ship volume was worked out in. */
        Ship onShip;
        UUID shipId;
        /** Whether it lies aboard that ship, so that it waits for its ship volume before it is shown. */
        boolean aboard;
        /** Its ship entry's number this frame, or -1 for none. */
        int shipEntry = -1;
        /** Whether the light reaches no nearer the camera than shadows reach ({@link #shadowsGone}). */
        boolean far;
        /** The frame the light was last drawn in, and when that was by the clock. */
        long lastSeen;
        long lastSeenNanos;
        double distance;
    }

    /** Brings the volumes of a frame's lights up to date, without ships' shadows. */
    public void frame(OcclusionGrid grid, List<? extends DrawnLight> lights, Vec3 camera) {
        frame(grid, null, null, lights, camera);
    }

    /**
     * Brings the volumes of a frame's lights up to date from {@code grid}, or a far light's own of {@code far}, and,
     * for lights a ship may shadow, its ship's grid ({@code ships}, null for none): takes back what the workers
     * finished, hands them the work on those due, forgets those not drawn lately, or every one as the grid is replaced
     * or goes, and numbers the ship entries.
     */
    public void frame(OcclusionGrid grid, FarGrids far, ShipShadows ships, List<? extends DrawnLight> lights,
        Vec3 camera) {
        frame++;
        partialWritten = false;
        wrappingWritten = false;
        coloredWritten = false;
        shipEntryWritten = false;
        farWritten = false;
        long start = clock.getAsLong();
        frameStart = start;
        if (grid != this.grid) {
            forgetAll();
            this.grid = grid;
        }
        this.ships = grid == null ? null : ships;
        this.far = far;
        cameraX = (int) Math.floor(camera.x);
        cameraY = (int) Math.floor(camera.y);
        cameraZ = (int) Math.floor(camera.z);
        shipEntries.clear();
        takeBack();
        if (grid != null) {
            workOn(lights, camera);
            takeBack();
            countAtWork();
            numberShipEntries();
        }
        cost.add(clock.getAsLong() - start);
    }

    /**
     * Hands over the work on the volumes due, by their rank ({@link Kept#tier}), then the nearest, while the workers
     * have room; and forgets those of lights not drawn lately.
     */
    private void workOn(List<? extends DrawnLight> lights, Vec3 camera) {
        due.clear();
        noted.clear();
        unhanded = 0;
        for (DrawnLight light : lights) {
            if (light.shadows()) {
                note(light, camera);
            }
        }
        due.sort(Comparator.comparingInt(Kept::tier).thenComparingDouble(k -> k.owner.distance));
        for (Kept k : due) {
            work(k);
        }
        forgetUnseen();
    }

    /** Counts the volumes noted this frame still under way on a worker or waiting for one. */
    private void countAtWork() {
        int working = 0;
        for (Kept k : noted) {
            working += k.job != null ? 1 : 0;
        }
        atWork = working + unhanded;
    }

    /** Notes a light with shadows drawn this frame, and whether its volumes are due. */
    private void note(DrawnLight light, Vec3 camera) {
        Held h = held.get(light);
        if (h == null) {
            h = carriedOver(light);
            held.put(light, h);
        }
        h.light = light;
        h.lastSeen = frame;
        h.lastSeenNanos = frameStart;
        h.distance = distanceFrom(light, camera);
        h.far = shadowsGone(light, h.distance);
        h.world.light = light;
        Occupancy read = VisibilityVolume.far(light) ? far.of(light) : grid;
        if (read != null) {
            h.world.grid = read;
        }
        if (!h.far && read != null) {
            noteDue(h.world);
        }
        noteShip(h);
    }

    /** The volumes of the light whose place a light took over this frame ({@link DrawnLight#tookOver}), or new ones. */
    private Held carriedOver(DrawnLight light) {
        Held before = light.tookOver() == null ? null : held.remove(light.tookOver());
        return before != null ? before : new Held();
    }

    /**
     * Notes a volume of a light drawn this frame: one under way is given up once its result would no longer serve,
     * left to finish otherwise; one not under way is due or not.
     */
    private void noteDue(Kept k) {
        if (k.job != null) {
            noted.add(k);
            k.job.givenUp |= !k.job.stillFor(k);
        } else if (k.due()) {
            noted.add(k);
            due.add(k);
        }
    }

    /**
     * Notes the ship that may shadow a light this frame and the light's place in its frame, and whether its ship
     * volume is due; a light without one, or whose ship has no grid, gives its ship volume up.
     */
    private void noteShip(Held h) {
        Ship ship = h.far || ships == null ? null : ships.of(h.light);
        ShipGrid shipGrid = ship == null ? null : ships.grid(ship);
        if (shipGrid == null || !ship.id().equals(h.shipId)) {
            release(h.ship);
            giveUp(h.ship);
            h.ship.readFrom = null;
            h.ship.homeless = null;
            h.ship.unshadowed = false;
            h.shipId = shipGrid == null ? null : ship.id();
        }
        h.onShip = shipGrid == null ? null : ship;
        if (h.onShip == null) {
            return;
        }
        h.aboard = h.light.ship() != null;
        h.ship.grid = shipGrid;
        h.ship.light = h.aboard ? h.light.inLevel() : h.place.at(h.light, ships.worldToPlot(ship));
        noteDue(h.ship);
    }

    /**
     * Brings a volume due up to date: one whose box's sections are found unchanged is kept, placed now if it waits for
     * a place; one too large to work out leaves its light unshadowed; otherwise a job is handed over, while the workers
     * have room, to take on another light's volume fitted the same, to work it out, or to look whether a block in its
     * box changed and work it out if so.
     */
    private void work(Kept k) {
        boolean outOfDate = k.outOfDate();
        if (!outOfDate && k.mayBeStale() && !k.done.sectionsChanged(k.grid)) {
            k.done.foundAt(k.grid.changes());
        }
        if (!outOfDate && !k.mayBeStale()) {
            if (k.homeless != null) {
                rehouse(k);
            }
            return;
        }
        if (inHand.size() >= workers.capacity()) {
            unhanded++;
            return;
        }
        VisibilityVolume into = k.takeSpare();
        if (!into.fit(k.light)) {
            release(k);
            k.homeless = null;
            k.unshadowed = true;
            unfit(k);
            k.keepSpare(k.done);
            k.done = into;
            k.readFrom = k.grid;
            return;
        }
        Kept same = outOfDate && !k.inShip ? fittedSame(k) : null;
        if (same != null) {
            hand(new VolumeJob(k, Work.COPY, into, same.done, same.doneNanos, null, cleared, handed++));
            return;
        }
        Work work = outOfDate ? Work.WORK : Work.CHECK;
        VisibilityVolume against = outOfDate ? null : k.done;
        hand(new VolumeJob(k, work, into, against, 0, blocksFor(k.grid, into, against), cleared, handed++));
    }

    /**
     * Another light's world volume fitted to a light just as this one, read from the same grid, worked out whole and
     * no section of its box changed since, which a copy serves as well as working it out; null for none.
     */
    private Kept fittedSame(Kept k) {
        Kept same = byFitting.get(Fitting.of(k.light));
        boolean serves = same != null && same != k && !same.forgotten && same.kept() != null && same.readFrom == k.grid
            && same.done.fits(k.light, 0) && same.done.lifted() == k.light.hasFacing()
            && (!same.done.mayBeStale(k.grid) || !same.done.sectionsChanged(k.grid));
        return serves ? same : null;
    }

    /** A copy of the grid's blocks for a job: those of the box fitted, and of the volume checked against, if any. */
    private static OccupancyView blocksFor(Occupancy grid, VisibilityVolume box, VisibilityVolume against) {
        int leastX = box.leastX;
        int leastY = box.leastY;
        int leastZ = box.leastZ;
        int mostX = box.leastX + box.sizeX - 1;
        int mostY = box.leastY + box.sizeY - 1;
        int mostZ = box.leastZ + box.sizeZ - 1;
        if (against != null) {
            leastX = Math.min(leastX, against.leastX);
            leastY = Math.min(leastY, against.leastY);
            leastZ = Math.min(leastZ, against.leastZ);
            mostX = Math.max(mostX, against.leastX + against.sizeX - 1);
            mostY = Math.max(mostY, against.leastY + against.sizeY - 1);
            mostZ = Math.max(mostZ, against.leastZ + against.sizeZ - 1);
        }
        return grid.copyOf(leastX, leastY, leastZ, mostX, mostY, mostZ);
    }

    /** Hands a job over, the volume it reads kept from being worked into until it is taken back. */
    private void hand(VolumeJob job) {
        job.kept.job = job;
        if (job.from != null) {
            job.from.readers++;
        }
        inHand.add(job);
        workers.hand(job);
    }

    /** Asks a volume's job, if any, to give up; it is dropped once taken back. */
    private static void giveUp(Kept k) {
        if (k.job != null) {
            k.job.givenUp = true;
        }
    }

    /**
     * Takes back the jobs the workers have finished: a volume worked out or taken on is shown, keeping its place in
     * the texture while its size holds, and the one it replaces kept as the spare; one checked and found as it was is
     * counted so; a job given up, or whose result no longer serves, is dropped.
     */
    private void takeBack() {
        Iterator<VolumeJob> all = inHand.iterator();
        while (all.hasNext()) {
            VolumeJob job = all.next();
            if (!job.finished) {
                continue;
            }
            all.remove();
            if (job.from != null) {
                job.from.readers--;
            }
            if (job.failure != null) {
                throw new IllegalStateException("A visibility volume's work failed", job.failure);
            }
            Kept k = job.kept;
            if (k.job == job) {
                k.job = null;
            }
            takeBack(k, job);
        }
    }

    private void takeBack(Kept k, VolumeJob job) {
        boolean serves = job.cleared == cleared && !job.givenUp && job.stillFor(k)
            && (!job.worked || job.mayShow(k));
        if (serves && job.work == Work.CHECK && !job.worked) {
            k.done.foundAt(job.blocks.changes());
        }
        if (!serves || !job.worked) {
            k.keepSpare(job.into);
            return;
        }
        VisibilityVolume replaced = k.done;
        unfit(k);
        k.done = job.into;
        k.keepSpare(replaced);
        k.readFrom = job.grid;
        k.version = ++versions;
        if (job.work == Work.COPY) {
            reused++;
            k.done.foundAt(job.fromMark);
            k.doneNanos = job.fromDone;
        } else {
            made++;
            k.doneNanos = clock.getAsLong();
        }
        if (!k.inShip) {
            byFitting.put(Fitting.of(k.done), k);
        }
        VisibilityVolume v = k.done;
        Shown worked = new Shown(-1, v.width(), v.height(), v.leastX, v.leastY, v.leastZ, v.sizeX, v.sizeY, v.sizeZ,
            v.columns, packed(v.clearLeast), packed(v.clearMost), v.solidSides, v.colored, v.partial(), v.wrapping());
        if (k.shown != null && k.shown.width() == v.width() && k.shown.height() == v.height()) {
            show(k, worked.at(k.shown.place()));
            return;
        }
        release(k);
        house(k, worked);
    }

    /** Shows a volume at its place in the texture, to be uploaded. */
    private static void show(Kept k, Shown placed) {
        k.shown = placed;
        k.homeless = null;
        k.unshadowed = false;
        k.upload = true;
    }

    /** Leaves a volume without a place, its light drawn without shadows until it finds one. */
    private static void leaveHomeless(Kept k, Shown worked) {
        k.shown = null;
        k.homeless = worked;
        k.unshadowed = true;
    }

    /**
     * Numbers the ship entries of the frame's lights a ship may shadow whose ship volume is shown, or which wait for
     * their first while aboard: the nearest {@link #MOST_SHIP_ENTRIES}, nearest first.
     */
    private void numberShipEntries() {
        for (Held h : held.values()) {
            h.shipEntry = -1;
            if (h.lastSeen == frame && h.onShip != null && !h.ship.unshadowed && (h.ship.shown != null || h.aboard)) {
                shipEntries.add(h);
            }
        }
        shipEntries.sort(Comparator.comparingDouble((Held h) -> h.distance));
        if (shipEntries.size() > MOST_SHIP_ENTRIES) {
            shipEntries.subList(MOST_SHIP_ENTRIES, shipEntries.size()).clear();
        }
        for (int at = 0; at < shipEntries.size(); at++) {
            shipEntries.get(at).shipEntry = at;
        }
    }

    /** A cell's coordinates packed a byte an axis. */
    private static int packed(int[] cell) {
        return cell[0] | cell[1] << BYTE_BITS | cell[2] << 2 * BYTE_BITS;
    }

    /**
     * Finds a volume a place in the texture: beside those shown, else by packing them all again, then, while a light
     * drawn this frame is left without one, growing the texture and at its largest forgetting the volumes of lights not
     * drawn. One still without a place is tried again each frame its light is drawn.
     */
    private void house(Kept k, Shown worked) {
        int place = atlas.place(worked.width(), worked.height());
        if (place >= 0) {
            show(k, worked.at(place));
            return;
        }
        leaveHomeless(k, worked);
        repack();
        while (anyDrawnHomeless() && (atlas.grow() || forgetEveryUnseen())) {
            repack();
        }
    }

    /**
     * Tries a volume waiting for a place again: in full while the texture can grow or holds unseen volumes to forget,
     * else only beside those shown, so a full texture is not packed again every frame.
     */
    private void rehouse(Kept k) {
        if (atlas.canGrow() || anyUnseen()) {
            house(k, k.homeless);
            return;
        }
        int place = atlas.place(k.homeless.width(), k.homeless.height());
        if (place >= 0) {
            show(k, k.homeless.at(place));
        }
    }

    /** Whether a volume is kept of a light not drawn this frame. */
    private boolean anyUnseen() {
        for (Held h : held.values()) {
            if (h.lastSeen != frame) {
                return true;
            }
        }
        return false;
    }

    /** Places every volume shown or waiting for a place again, a far light's last, each to be uploaded again. */
    private void repack() {
        atlas.clear();
        if (maskPlace >= 0) {
            maskPlace = atlas.place(ShadowMask.WIDTH, ShadowMask.HEIGHT);
            maskUpload = true;
        }
        List<Kept> placed = new ArrayList<>();
        for (Held h : held.values()) {
            addKept(placed, h.world);
            addKept(placed, h.ship);
        }
        // Far lights last, so that where room runs out no other light loses its shadows to one.
        placed.sort(Comparator.comparing((Kept k) -> VisibilityVolume.far(k.light))
            .thenComparingInt(k -> -k.kept().height()));
        for (Kept k : placed) {
            Shown v = k.kept();
            int place = atlas.place(v.width(), v.height());
            if (place >= 0) {
                show(k, v.at(place));
            } else {
                leaveHomeless(k, v);
            }
        }
    }

    private static void addKept(List<Kept> into, Kept k) {
        if (k.kept() != null) {
            into.add(k);
        }
    }

    /** Whether a light drawn this frame has a volume waiting for a place. */
    private boolean anyDrawnHomeless() {
        for (Held h : held.values()) {
            if (h.lastSeen == frame && (h.world.homeless != null || h.ship.homeless != null)) {
                return true;
            }
        }
        return false;
    }

    /** Gives a volume's place in the texture back, showing nothing for it until it is placed again. */
    private void release(Kept k) {
        if (k.shown != null) {
            atlas.free(k.shown.place());
            k.shown = null;
        }
    }

    /**
     * Forgets the volumes of lights not drawn for half a minute ({@link KeptWhileNeeded#NANOS}), and of those unseen
     * the longest beyond {@link #MOST_UNSEEN}, giving their places back.
     */
    private void forgetUnseen() {
        unseen.clear();
        Iterator<Held> all = held.values().iterator();
        while (all.hasNext()) {
            Held h = all.next();
            letSpareGoAtRest(h.world);
            letSpareGoAtRest(h.ship);
            if (h.lastSeen == frame) {
                continue;
            }
            if (frameStart - h.lastSeenNanos > SPARE_KEPT_NANOS) {
                dropWork(h.world);
                dropWork(h.ship);
            }
            if (frameStart - h.lastSeenNanos > KeptWhileNeeded.NANOS) {
                forget(h.world);
                forget(h.ship);
                all.remove();
            } else {
                unseen.add(h);
            }
        }
        if (unseen.size() > MOST_UNSEEN) {
            unseen.sort(Comparator.comparingLong((Held h) -> h.lastSeen));
            forget(unseen.subList(0, unseen.size() - MOST_UNSEEN));
        }
    }

    /**
     * Gives up the work under way on a volume whose light has not been drawn of late, letting its spare go: it is
     * worked out again once its light is drawn, the volume shown until then as it was.
     */
    private static void dropWork(Kept k) {
        giveUp(k);
        k.spare = null;
    }

    /** Lets a volume's spare go once it has rested {@link #SPARE_KEPT_NANOS} since it was last worked out. */
    private void letSpareGoAtRest(Kept k) {
        if (k.job == null && k.doneNanos != 0 && frameStart - k.doneNanos > SPARE_KEPT_NANOS) {
            k.spare = null;
        }
    }

    /** Forgets those volumes, giving their places back and their jobs up. */
    private void forget(List<Held> gone) {
        for (Held h : gone) {
            forget(h.world);
            forget(h.ship);
            held.remove(h.light);
        }
    }

    /** Forgets a volume, giving its place back and its job up. */
    private void forget(Kept k) {
        release(k);
        giveUp(k);
        k.forgotten = true;
        unfit(k);
    }

    /** Takes a volume's last worked out off the fittings others may copy, as it goes or is replaced. */
    private void unfit(Kept k) {
        if (k.done != null && byFitting.get(Fitting.of(k.done)) == k) {
            byFitting.remove(Fitting.of(k.done));
        }
    }

    /**
     * Forgets every volume of a light not drawn this frame, when the texture has no room left for one that is;
     * whether there was any to forget.
     */
    private boolean forgetEveryUnseen() {
        unseen.clear();
        for (Held h : held.values()) {
            if (h.lastSeen != frame) {
                unseen.add(h);
            }
        }
        forget(unseen);
        return !unseen.isEmpty();
    }

    /** Reclaims finished work without scheduling more and expires the last lit frame even when drawing stops. */
    void idle() {
        if (grid != null && clock.getAsLong() - frameStart > KeptWhileNeeded.NANOS) {
            clear();
        }
        takeBack();
        takeMarksBack();
    }

    /** Forgets every volume and the mask's planes, their jobs given up and dropped once taken back. */
    private void forgetAll() {
        for (VolumeJob job : inHand) {
            job.givenUp = true;
        }
        cleared++;
        due.clear();
        noted.clear();
        unseen.clear();
        atWork = 0;
        held.clear();
        byFitting.clear();
        atlas.clear();
        Arrays.fill(planes, null);
        planeCount = 0;
        planesValid = 0;
        maskPlace = -1;
    }

    /**
     * Forgets every volume and the grids they were read from, as the player leaves the level or another backend takes
     * over; the jobs in hand are given up and dropped as they are taken back, so none is handed over beside the mask's
     * job still marking its copy and scratch.
     */
    public void clear() {
        forgetAll();
        grid = null;
        ships = null;
        shipEntries.clear();
    }

    /** Whether a light so far from the camera reaches only where shadows have faded out, as a far light's never do. */
    static boolean shadowsGone(DrawnLight light, double distance) {
        return !VisibilityVolume.far(light) && distance - light.reach() > SHADOWS_REACH;
    }

    /** The distance from the camera to the nearest point of a light's stretch, in blocks. */
    static double distanceFrom(DrawnLight light, Vec3 camera) {
        return Math.sqrt(light.distanceSquaredTo(camera.x, camera.y, camera.z));
    }

    /**
     * Whether a light of the frame last brought up to date shows nothing yet, as its entries tell the shader: it waits
     * for its first volume, or a far one for that of its own cone or for room, or, aboard a ship, for its first ship
     * volume. A renderer reports it as held back.
     */
    public boolean waiting(DrawnLight light) {
        Held h = grid == null || !light.shadows() ? null : held.get(light);
        if (h == null) {
            return false;
        }
        boolean worldWaits = !h.far && !h.world.lights() && !lacksRoom(light);
        boolean shipWaits = h.shipEntry >= 0 && h.aboard && h.ship.shown == null;
        return worldWaits || shipWaits;
    }

    /**
     * Whether a light of the frame last brought up to date asks for shadows and is drawn without, as its volume finds
     * no room in the texture or is too large: its beam in the air would pass every wall. Not so a far one, left dark.
     */
    boolean lacksRoom(DrawnLight light) {
        Held h = grid == null || !light.shadows() ? null : held.get(light);
        return h != null && !h.far && h.world.unshadowed && !VisibilityVolume.far(light);
    }

    /** Whether a light of that frame has colored glass in its reach, in the world or aboard the ship it may lie on. */
    boolean reachesGlass(DrawnLight light) {
        Held h = grid == null || !light.shadows() ? null : held.get(light);
        return h != null && (colored(h.world) || colored(h.ship));
    }

    private static boolean colored(Kept k) {
        return k.shown != null && k.shown.colored();
    }

    /**
     * Writes a light's {@code LuminelShadow} (luminel:occlusion.glsl) for the frame last brought up to date. Two vec4s,
     * the least and most corner of its clear box in blocks from the camera's block, the least's w 1 while the light
     * waits for its volume and the most's w 1 for a far light; a light drawn without shadows has a box holding
     * every place, one waiting a box holding none. Then an ivec4: the volume's place from the camera's block, ten bits
     * an axis less {@link #ORIGIN_BIAS}, {@link #COLORED} for a volume holding a color a cell and {@link #PARTIAL} for
     * one holding blocks filled in part; its size in cells, a byte an axis, slices a row in the top byte; its
     * rectangle's place, {@code x | y << 16}; and its ship entry's number from 1, 0 for none.
     */
    @Override
    public void write(ByteBuffer into, DrawnLight light) {
        Held h = grid == null || !light.shadows() ? null : held.get(light);
        int shipEntry = h == null ? 0 : h.shipEntry + 1;
        shipEntryWritten |= shipEntry > 0;
        boolean farLight = VisibilityVolume.far(light);
        farWritten |= farLight;
        if (h == null || h.far || h.world.unshadowed && !farLight) {
            empty(into, -EVERYWHERE, EVERYWHERE, false, farLight, shipEntry);
            return;
        }
        Shown v = h.world.shown;
        if (!h.world.lights()) {
            empty(into, EVERYWHERE, -EVERYWHERE, true, farLight, shipEntry);
            return;
        }
        int offX = v.leastX() - cameraX;
        int offY = v.leastY() - cameraY;
        int offZ = v.leastZ() - cameraZ;
        int most = (1 << ORIGIN_BITS) - 1 - ORIGIN_BIAS;
        if (Math.min(Math.min(offX, offY), offZ) < -ORIGIN_BIAS || Math.max(Math.max(offX, offY), offZ) > most) {
            float least = farLight ? EVERYWHERE : -EVERYWHERE;
            empty(into, least, -least, farLight, farLight, shipEntry);
            return;
        }
        int solid = intoSolid ? v.solidSides() : 0;
        putCorner(into, offX, offY, offZ, v.clearLeast(), solid, false);
        into.putFloat(0F);
        putCorner(into, offX, offY, offZ, v.clearMost(), solid, true);
        into.putFloat(farLight ? 1F : 0F);
        into.putInt(offX + ORIGIN_BIAS | offY + ORIGIN_BIAS << ORIGIN_BITS | offZ + ORIGIN_BIAS << 2 * ORIGIN_BITS
            | (v.colored() ? COLORED : 0) | (v.partial() ? PARTIAL : 0));
        partialWritten |= v.partial();
        wrappingWritten |= v.wrapping();
        coloredWritten |= v.colored();
        into.putInt(v.packedSize());
        into.putInt(v.place()).putInt(shipEntry);
    }

    /**
     * Writes a corner of the clear box as a place from the camera's block: the volume's offset from it plus the
     * corner's cell, packed a byte an axis, and its middle, held out as far as {@link #edge} says.
     */
    private static void putCorner(ByteBuffer into, int offX, int offY, int offZ, int cell, int solidSides,
        boolean far) {
        into.putFloat(offX + (cell & BYTE_MASK) + 0.5F + edge(0, solidSides, far))
            .putFloat(offY + (cell >> BYTE_BITS & BYTE_MASK) + 0.5F + edge(1, solidSides, far))
            .putFloat(offZ + (cell >> 2 * BYTE_BITS & BYTE_MASK) + 0.5F + edge(2, solidSides, far));
    }

    /**
     * How far past its outer cell's middle, in cells, the clear box holds places along an axis, on its far side or
     * its near one: into the next layer as far as {@link #SOLID_REACH} allows where that layer stops light wholly,
     * else {@link #NO_SHARE}.
     */
    static float edge(int axis, int solidSides, boolean far) {
        int side = 2 * axis + (far ? 1 : 0);
        float past = (solidSides >> side & 1) != 0 ? SOLID_REACH : NO_SHARE;
        return far ? past : -past;
    }

    /**
     * Writes an entry with no volume: its clear box from {@code least} to {@code most} on every axis, whether the
     * light is dark or waits for its first volume, whether it is far, and its ship entry's number.
     */
    private static void empty(ByteBuffer into, float least, float most, boolean waiting, boolean far, int shipEntry) {
        into.putFloat(least).putFloat(least).putFloat(least).putFloat(waiting ? 1F : 0F);
        into.putFloat(most).putFloat(most).putFloat(most).putFloat(far ? 1F : 0F);
        into.putInt(0).putInt(0).putInt(0).putInt(shipEntry);
    }

    /**
     * Writes the ship entries numbered for the frame last brought up to date, the nearest lights' first, from the
     * buffer's position on; how many it wrote.
     */
    public int writeShipEntries(ByteBuffer into) {
        for (Held h : shipEntries) {
            writeShipEntry(into, h);
        }
        return shipEntries.size();
    }

    /**
     * Writes a light's {@code LuminelShipShadow} (luminel:occlusion.glsl). Three vec4s, the rows of the matrix taking a
     * place from the camera's block to its ship volume's cells ({@link #placeToCells}); two vec4s, the least and most
     * corner of its clear box in those cells, the least's w 1 while a light aboard waits for its first ship volume (a
     * box then holding none); then an ivec4 of the volume's size and rectangle's place, packed as in its
     * {@code LuminelShadow}, 1 for a partial volume, and a zero.
     */
    private void writeShipEntry(ByteBuffer into, Held h) {
        Shown v = h.ship.shown;
        if (v == null) {
            for (int row = 0; row < MATRIX_ROWS; row++) {
                into.putFloat(0F).putFloat(0F).putFloat(0F).putFloat(0F);
            }
            empty(into, EVERYWHERE, -EVERYWHERE, true, false, 0);
            return;
        }
        placeToCells(ships.worldToPlot(h.onShip), cameraX, cameraY, cameraZ, v.leastX(), v.leastY(), v.leastZ(),
            toCells);
        into.putFloat((float) toCells.m00()).putFloat((float) toCells.m10()).putFloat((float) toCells.m20())
            .putFloat((float) toCells.m30());
        into.putFloat((float) toCells.m01()).putFloat((float) toCells.m11()).putFloat((float) toCells.m21())
            .putFloat((float) toCells.m31());
        into.putFloat((float) toCells.m02()).putFloat((float) toCells.m12()).putFloat((float) toCells.m22())
            .putFloat((float) toCells.m32());
        int solid = intoSolid ? v.solidSides() : 0;
        putCell(into, v.clearLeast(), solid, false);
        into.putFloat(0F);
        putCell(into, v.clearMost(), solid, true);
        into.putFloat(0F);
        into.putInt(v.packedSize()).putInt(v.place()).putInt(v.partial() ? 1 : 0).putInt(0);
        partialWritten |= v.partial();
        wrappingWritten |= v.wrapping();
    }

    /**
     * Whether an entry written since the frame was brought up to date names a partial volume, so the frame
     * is drawn by the shader that reads them ({@link ShaderContract#PARTIAL_DEFINE}).
     */
    public boolean partialWritten() {
        return partialWritten;
    }

    /**
     * The frame block's bits for the entries written since the frame was brought up to date: whether any names a
     * colored volume ({@link LightBlocks#VOLUMES_COLORED}) and whether any a ship entry
     * ({@link LightBlocks#SHIP_ENTRIES}) or is a far light's ({@link LightBlocks#FAR_ENTRIES}), so the shader looks
     * each up only then.
     */
    public int entryBits() {
        return (coloredWritten ? LightBlocks.VOLUMES_COLORED : 0) | (shipEntryWritten ? LightBlocks.SHIP_ENTRIES : 0)
            | (farWritten ? LightBlocks.FAR_ENTRIES : 0);
    }

    /**
     * Whether an entry written since the frame was brought up to date names a volume whose cells keep side shares, so
     * the frame is drawn by the shader reading them too ({@link ShaderContract#WRAPPING_DEFINE}).
     */
    public boolean wrappingWritten() {
        return wrappingWritten;
    }

    /** How the frame's pass reads the volumes, by the entries written since it was brought up to date. */
    public DepthGpu.VolumeRead read() {
        if (wrappingWritten) {
            return DepthGpu.VolumeRead.WRAPPING;
        }
        return partialWritten ? DepthGpu.VolumeRead.PARTIAL : DepthGpu.VolumeRead.PLAIN;
    }

    /** Writes a corner cell of a clear box, packed a byte an axis, held out as far as {@link #edge} says. */
    private static void putCell(ByteBuffer into, int cell, int solidSides, boolean far) {
        into.putFloat((cell & BYTE_MASK) + edge(0, solidSides, far))
            .putFloat((cell >> BYTE_BITS & BYTE_MASK) + edge(1, solidSides, far))
            .putFloat((cell >> 2 * BYTE_BITS & BYTE_MASK) + edge(2, solidSides, far));
    }

    /**
     * Writes into {@code into}, and gives, the transform taking a place, in blocks from the corner of the camera's
     * block, to a ship volume's cells, counted from the middle of its least. Composed in doubles, the plot's
     * coordinates 20 million blocks out cancel, leaving numbers a float holds to under a thousandth of a cell.
     */
    static Matrix4d placeToCells(Matrix4dc worldToPlot, int cameraX, int cameraY, int cameraZ, int leastX, int leastY,
        int leastZ, Matrix4d into) {
        return into.set(worldToPlot).translate(cameraX, cameraY, cameraZ)
            .translateLocal(-leastX - 0.5, -leastY - 0.5, -leastZ - 0.5);
    }

    /**
     * Puts the lights reaching round the camera, {@code count} of them by their places in {@code lights}, in the
     * order their entries are to be written in: first those holding a plane of the mask, each in its plane's place,
     * so that the shader finds a light's bit by its place in the block. A light keeps its plane while it reaches
     * round the camera; the last takes the place of one that left. Then has the planes due marked.
     */
    @Override
    public void order(List<? extends DrawnLight> lights, int[] roundCamera, int count) {
        if (grid == null) {
            planesValid = 0;
            return;
        }
        long start = clock.getAsLong();
        int seen = 0;
        for (int at = 0; at < count; at++) {
            int plane = planeOf(lights.get(roundCamera[at]));
            seen |= plane < 0 ? 0 : 1 << plane;
        }
        for (int plane = planeCount - 1; plane >= 0; plane--) {
            if ((seen >> plane & 1) == 0) {
                leavePlane(plane);
            }
        }
        int others = 0;
        for (int at = 0; at < count; at++) {
            others = takePlace(lights.get(roundCamera[at]), roundCamera[at], others);
        }
        System.arraycopy(planeIndex, 0, roundCamera, 0, planeCount);
        System.arraycopy(otherIndex, 0, roundCamera, planeCount, others);
        markPlanes();
        maskCost.add(clock.getAsLong() - start);
    }

    /**
     * The plane a light holds, or that of the light whose place it took over this frame, now its own; or -1. A far
     * light holds none, as its volume says nothing of the blocks outside its cone, which it may light the moment it
     * turns.
     */
    private int planeOf(DrawnLight light) {
        if (VisibilityVolume.far(light)) {
            return -1;
        }
        int plane = heldPlane(light);
        if (plane < 0 && light.tookOver() != null) {
            plane = heldPlane(light.tookOver());
            if (plane >= 0) {
                planes[plane] = light;
            }
        }
        return plane;
    }

    /** The plane a light holds, or -1. */
    private int heldPlane(DrawnLight light) {
        for (int plane = 0; plane < planeCount; plane++) {
            if (planes[plane] == light) {
                return plane;
            }
        }
        return -1;
    }

    /** Gives a plane up, the last plane's light taking its place, to be marked again there. */
    private void leavePlane(int plane) {
        planeCount--;
        planes[plane] = planes[planeCount];
        markedFrom[plane] = UNMARKED;
        planes[planeCount] = null;
    }

    /**
     * Notes a light reaching round the camera, by its place in the frame's lights, at its plane, taking a free plane
     * if it holds none, or else among the {@code others} written after the planes, in the order given; how many
     * those are now.
     */
    private int takePlace(DrawnLight light, int index, int others) {
        int plane = planeOf(light);
        if (plane < 0 && planeCount < ShadowMask.LIGHTS && !VisibilityVolume.far(light)) {
            plane = planeCount++;
            planes[plane] = light;
            markedFrom[plane] = UNMARKED;
        }
        if (plane >= 0) {
            planeIndex[plane] = index;
            return others;
        }
        otherIndex[others] = index;
        return others + 1;
    }

    /**
     * Brings the mask's planes up to date: the window kept round the camera, the planes a worker has marked taken
     * back, those whose lights' volumes have changed and rested since handed over to be marked again, and the planes
     * that hold good noted.
     */
    private void markPlanes() {
        planesValid = 0;
        takeMarksBack();
        if (planeCount == 0 || maskPlace < 0 && !placeMask()) {
            return;
        }
        if (mask.follow(cameraX, cameraY, cameraZ)) {
            Arrays.fill(markedFrom, UNMARKED);
            maskUpload = true;
        }
        if (maskJob == null) {
            handMarks();
            takeMarksBack();
        }
        for (int plane = 0; plane < planeCount; plane++) {
            long shows = shows(planes[plane]);
            planesValid |= shows != UNMARKED && shows == markedFrom[plane] ? 1 << plane : 0;
        }
    }

    /**
     * Hands a worker the planes due to be marked, each from the volume its light shows now, in a copy of the mask, the
     * volumes kept from being worked into until the job is taken back.
     */
    private void handMarks() {
        int due = 0;
        int[] dueIn = new int[planeCount];
        for (int plane = 0; plane < planeCount; plane++) {
            long shows = shows(planes[plane]);
            if (shows != UNMARKED && shows != markedFrom[plane] && mayMark(planes[plane])) {
                dueIn[due++] = plane;
            }
        }
        if (due == 0) {
            return;
        }
        marking.copyFrom(mask);
        MaskJob job = new MaskJob(marking, due, cleared, maskScratch);
        for (int at = 0; at < due; at++) {
            int plane = dueIn[at];
            job.planes[at] = plane;
            job.lights[at] = planes[plane];
            job.marks[at] = shows(planes[plane]);
            job.volumes[at] = job.marks[at] == NO_SHADOW ? null : held.get(planes[plane]).world.done;
            if (job.volumes[at] != null) {
                job.volumes[at].readers++;
            }
        }
        maskJob = job;
        workers.hand(job);
    }

    /**
     * Takes back the planes a worker has marked, if done: its copy of the mask takes the mask's place, each plane
     * counted marked from what its light shows unless the light or its volume changed meanwhile, and all emptied as the
     * window follows the camera where it moved since; dropped where every volume was given up since.
     */
    private void takeMarksBack() {
        MaskJob job = maskJob;
        if (job == null || !job.finished) {
            return;
        }
        maskJob = null;
        maskScratch = job.scratch;
        for (VisibilityVolume volume : job.volumes) {
            if (volume != null) {
                volume.readers--;
            }
        }
        if (job.failure != null) {
            throw new IllegalStateException("Marking the shadow mask failed", job.failure);
        }
        if (job.cleared != cleared) {
            return;
        }
        marking = mask;
        mask = job.into;
        for (int at = 0; at < job.planes.length; at++) {
            int plane = job.planes[at];
            boolean still = plane < planeCount && planes[plane] == job.lights[at]
                && shows(planes[plane]) == job.marks[at];
            markedFrom[plane] = still ? job.marks[at] : UNMARKED;
        }
        maskUpload = true;
    }

    /** Finds the mask a place in the texture, beside the volumes; whether there was room. */
    private boolean placeMask() {
        maskPlace = atlas.place(ShadowMask.WIDTH, ShadowMask.HEIGHT);
        maskUpload = true;
        return maskPlace >= 0;
    }

    /**
     * Which volume a light's entry shows this frame, by its count; {@link #NO_SHADOW} for an entry showing no shadow
     * anywhere; {@link #UNMARKED} for one no plane can stand for: a light waiting for its volume, or one a ship may
     * shadow, whose ship volume the shader reads by its entry.
     */
    private long shows(DrawnLight light) {
        Held h = light.shadows() ? held.get(light) : null;
        if (h == null || h.far || h.world.unshadowed) {
            return h != null && h.shipEntry >= 0 ? UNMARKED : NO_SHADOW;
        }
        return h.shipEntry >= 0 || h.world.shown == null ? UNMARKED : h.world.version;
    }

    /**
     * Whether a light's plane may be marked now: its volume stands as its entry shows it, not being worked out again,
     * and has rested.
     */
    private boolean mayMark(DrawnLight light) {
        Held h = light.shadows() ? held.get(light) : null;
        if (h == null || h.far || h.world.unshadowed) {
            return true;
        }
        return h.world.job == null && h.world.readFrom == h.world.grid
            && clock.getAsLong() - h.world.doneNanos >= RESTED_NANOS;
    }

    /**
     * Writes the frame's row for the mask: its window's least block from the camera's block, and the planes that hold
     * good this frame, a bit each, none for a frame without it.
     */
    @Override
    public void writeMask(ByteBuffer into) {
        into.putInt(mask.originX() - cameraX).putInt(mask.originY() - cameraY).putInt(mask.originZ() - cameraZ)
            .putInt(planesValid);
    }

    /** The mask's place in the texture, as {@code x | y << 16}; 0 while it has none, when no plane holds good. */
    @Override
    public int maskPlace() {
        return Math.max(maskPlace, 0);
    }

    /** The lights of the frame last ordered that may be shadowed at a block, a bit each by their places. */
    int maskAt(int x, int y, int z) {
        return mask.at(x, y, z) | ~planesValid;
    }

    /**
     * The texture's size in texels, which a renderer makes its texture at, again as it grows: a single texel until a
     * volume is first placed.
     */
    public int textureWidth() {
        return atlas.used() ? atlas.width() : 1;
    }

    public int textureHeight() {
        return atlas.used() ? atlas.height() : 1;
    }

    /** Hands over every volume worked out or moved since the last upload, then counts them uploaded. */
    public void upload(Upload upload) {
        for (Held h : held.values()) {
            upload(upload, h.world);
            upload(upload, h.ship);
        }
        if (maskUpload && maskPlace >= 0) {
            upload.rectangle(maskPlace & (1 << HALF_BITS) - 1, maskPlace >>> HALF_BITS, ShadowMask.WIDTH,
                ShadowMask.HEIGHT, mask.texels());
        }
        maskUpload = false;
    }

    private static void upload(Upload upload, Kept k) {
        if (k.upload && k.shown != null) {
            Shown v = k.shown;
            int bytes = v.width() * v.height() * VisibilityVolume.TEXEL_BYTES;
            upload.rectangle(v.place() & (1 << HALF_BITS) - 1, v.place() >>> HALF_BITS, v.width(), v.height(),
                k.done.texels.duplicate().position(0).limit(bytes));
        }
        k.upload = false;
    }

    /** Has every volume shown uploaded again, as into a texture made anew. */
    public void uploadAllAgain() {
        for (Held h : held.values()) {
            h.world.upload = true;
            h.ship.upload = true;
        }
        maskUpload = true;
    }

    /** What the last frame's volumes and the mask's planes cost the processor, in nanoseconds, apart. */
    public long lastFrameNanos() {
        return cost.lastNanos();
    }

    public long lastMaskNanos() {
        return maskCost.lastNanos();
    }

    /** How many volumes the last frame left due ({@link #atWork}), for the play tests' timings. */
    public int atWork() {
        return atWork;
    }

    /** How many of the mask's planes hold good this frame, of those held by lights round the camera. */
    public int planesMarked() {
        return Integer.bitCount(planesValid);
    }

    public int planes() {
        return planeCount;
    }

    /** How many volumes have been worked out since the volumes were made. */
    public long made() {
        return made;
    }

    /** How many volumes have been taken on from another light's fitted the same, rather than worked out. */
    public long reused() {
        return reused;
    }

    /**
     * Has each clear box reach into the whole layers of solid blocks beside it from the next frame, as players have
     * it, or stop at its clear cells' middles.
     */
    public void reachIntoSolid(boolean on) {
        intoSolid = on;
    }

    /** What working out, packing and marking the volumes cost the processor a frame of late, in milliseconds. */
    public double frameMillis() {
        return cost.averageMillis() + maskCost.averageMillis();
    }

    /**
     * What the volumes cost the render thread a frame, and how many are made, held, shown colored for the frame's
     * lights, shown with clear boxes reaching into solid blocks, in ships, left to work on, and taken on from another
     * light's, and the workers, for the renderer's report.
     */
    public String report() {
        int inShips = 0;
        int colored = 0;
        int intoWalls = 0;
        for (Held h : held.values()) {
            inShips += h.ship.shown == null ? 0 : 1;
            boolean shown = h.lastSeen == frame && h.world.shown != null;
            colored += shown && h.world.shown.colored() ? 1 : 0;
            intoWalls += shown && intoSolid && h.world.shown.solidSides() != 0 ? 1 : 0;
        }
        return String.format(Locale.ROOT, "volumes %.3f ms avg, %.3f ms worst a frame, %d made, %d held, %d colored,"
            + " %d clear into solid blocks, %d in ships, %d of %d round the camera masked in %.3f ms avg, %.3f ms"
            + " worst a frame, %d at work, %d reused, on %d workers", cost.averageMillis(), cost.mostMillis(), made,
            held.size(), colored, intoWalls, inShips, Integer.bitCount(planesValid), planeCount,
            maskCost.averageMillis(), maskCost.mostMillis(), atWork, reused, workers.threads());
    }
}

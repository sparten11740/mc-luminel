package dev.luminel.render;

import dev.luminel.lights.DrawnLight;
import dev.luminel.lights.RecentCost;
import dev.luminel.lights.Ship;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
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
 * shader: worked out on the CPU within {@link #BUDGET_NANOS} a frame, again only as a light moves or a block in its box
 * changes, and kept a while after its light stops being drawn. A light waiting for its first volume is not shown, so
 * it never shines through a wall; a light one of Sable's ships may shadow gets a second volume in the ship's frame
 * ({@link ShipShadows}), which a light aboard waits for too. A light is known by its object, which the registry keeps
 * the same from frame to frame.
 *
 * <p>The first {@link ShadowMask#LIGHTS} lights reaching round the camera each hold a plane of the mask
 * ({@link ShadowMask}), marked from the light's volume once that has stood half a second, so that a pixel reads only
 * the lights that may be shadowed where it lies. A plane not marked yet, or of a light a ship may shadow, counts as
 * shadowed everywhere.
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
    /** A clear box's corner far enough out to hold every place, or none. */
    static final float EVERYWHERE = 1e30F;
    /**
     * The time a frame may spend on volumes, looking for changed blocks included, in nanoseconds: a millisecond. The
     * first volume due always gets on by a few hundred cells.
     */
    static final long BUDGET_NANOS = 1_000_000L;
    /** How far a light may move, in blocks, before its volume is worked out again. */
    static final double MOVE_TOLERANCE = 1.0 / 8;
    /** The most volumes kept for lights not drawn this frame, the longest unseen forgotten first. */
    static final int MOST_UNSEEN = LightBlocks.MAX_LIGHTS;
    /** Where the shader has faded shadows out, in blocks from the camera: a light reaching no nearer needs none. */
    static final double SHADOWS_REACH = 48;
    /** What a box's place from the camera's block is shifted by to fit ten bits an axis. */
    static final int ORIGIN_BIAS = 512;
    private static final int ORIGIN_BITS = 10;
    /** The bit of an entry's place that says its volume holds a colour a cell ({@link VisibilityVolume#coloured}). */
    static final int COLOURED = 1 << 3 * ORIGIN_BITS;
    /** The bit of an entry's place that says its volume is partial ({@link VisibilityVolume#partial}). */
    static final int PARTIAL = COLOURED << 1;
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
     * The time a frame may spend marking the mask's planes, in nanoseconds; the first plane due is always marked.
     */
    static final long MASK_BUDGET_NANOS = 500_000L;
    /**
     * How long a volume must have stood as it is before the mask's plane is marked from it, in nanoseconds, so that
     * a light on the move, its volume worked out again every few frames, costs no plane each time.
     */
    static final long RESTED_NANOS = 500_000_000L;
    /**
     * How long since a volume was last worked out it keeps a spare buffer for its next texels, in nanoseconds: a light
     * moving works its volume out again each eighth of a block, and one at rest needs none; and how long a light not
     * drawn keeps the work under way on its volume.
     */
    static final long SPARE_KEPT_NANOS = 2_000_000_000L;
    /** What a plane of the mask was marked from: nothing yet, or a light that shows no shadow anywhere. */
    private static final long UNMARKED = -1;
    private static final long NO_SHADOW = 0;

    /** The clock the budget is kept by, in nanoseconds. */
    private final LongSupplier clock;
    private final Map<DrawnLight, Held> held = new IdentityHashMap<>();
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
    private final ShadowMask mask = new ShadowMask();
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
    private final byte[][] maskScratch = new byte[2][0];
    private final RecentCost maskCost = new RecentCost(TIMED_FRAMES);
    /** A ship entry's matrix on its way to the block. */
    private final Matrix4d toCells = new Matrix4d();
    private OcclusionGrid grid;
    /** The ships that may shadow the frame's lights, or null for a frame drawing no ship's shadows. */
    private ShipShadows ships;
    /** The block the frame's camera is in, which the entries' places are counted from. */
    private int cameraX;
    private int cameraY;
    private int cameraZ;
    private long frame;
    /** When the frame being brought up to date began, by the clock. */
    private long frameStart;
    private long made;
    /** How many volumes the last frame left due: those the budget did not reach, and those it left unfinished. */
    private int atWork;
    /** Whether an entry written this frame names a partial volume. */
    private boolean partialWritten;
    /** Whether an entry written this frame names a volume whose cells keep side shares. */
    private boolean wrappingWritten;

    /** Volumes kept within the budget by the system's clock. */
    public VisibilityVolumes() {
        this(System::nanoTime);
    }

    /** Volumes kept within the budget by {@code clock}, in nanoseconds. */
    VisibilityVolumes(LongSupplier clock) {
        this.clock = clock;
    }

    /** Takes a rectangle of the texture to upload: its place, size and texels, its rows one after another. */
    public interface Upload {
        void rectangle(int x, int y, int width, int height, ByteBuffer texels);
    }

    /**
     * A volume as the shader sees it: its rectangle's place ({@code x | y << 16}) and size, its box's least block, size
     * in cells and slices a row, its clear box's corners packed a byte an axis, and whether it holds a colour a cell
     * and whether it is partial.
     */
    private record Shown(int place, int width, int height, int leastX, int leastY, int leastZ, int sizeX, int sizeY,
        int sizeZ, int columns, int clearLeast, int clearMost, boolean coloured, boolean partial, boolean wrapping) {
        /** The same volume at another place in the texture. */
        Shown at(int moved) {
            return new Shown(moved, width, height, leastX, leastY, leastZ, sizeX, sizeY, sizeZ, columns, clearLeast,
                clearMost, coloured, partial, wrapping);
        }

        /** Its size in cells, a byte an axis, with its slices a row in the top byte, as an entry packs them. */
        int packedSize() {
            return sizeX | sizeY << BYTE_BITS | sizeZ << 2 * BYTE_BITS | columns << 3 * BYTE_BITS;
        }
    }

    /**
     * One of a light's volumes as kept, in the world or in a ship's frame: the one being worked on, the one shown, if
     * any, and what it is read from.
     */
    private static final class Kept {
        final VisibilityVolume volume = new VisibilityVolume();
        /** The light it is for, whose distance orders the work. */
        final Held owner;
        /** Whether it is a ship volume rather than the light's volume in the world. */
        final boolean inShip;
        /** This frame's grid to read, and the light at its place there. */
        Occupancy grid;
        DrawnLight light;
        /** The grid the volume at work, or else the one shown, was read from. */
        Occupancy readFrom;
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
         * Whether it is due to be looked at in the frame's budget: out of date, waiting for a place, or one whose grid
         * has changed since, where a block in its box may have.
         */
        boolean due() {
            return outOfDate() || homeless != null || shown != null && volume.mayBeStale(grid);
        }

        /** Whether it is to be worked on whatever its blocks: under way, never worked out, moved, or another grid's. */
        boolean outOfDate() {
            return volume.working() || !volume.fits(light, MOVE_TOLERANCE) || readFrom != grid;
        }

        /** Whether a block in the box of the volume it has, shown or waiting for a place, has changed in its grid. */
        boolean stale() {
            return (shown != null || homeless != null) && volume.stale(grid);
        }

        /** The volume it has, shown or waiting for a place, or null. */
        Shown kept() {
            return shown != null ? shown : homeless;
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
        /** Whether the light reaches no nearer the camera than shadows reach. */
        boolean far;
        /** The frame the light was last drawn in, and when that was by the clock. */
        long lastSeen;
        long lastSeenNanos;
        double distance;
    }

    /** Brings the volumes of a frame's lights up to date, without ships' shadows. */
    public void frame(OcclusionGrid grid, List<? extends DrawnLight> lights, Vec3 camera) {
        frame(grid, null, lights, camera);
    }

    /**
     * Brings the volumes of a frame's lights up to date from {@code grid} and, for lights a ship may shadow, its ship's
     * grid ({@code ships}, null for none): works on those due within the budget, forgets those not drawn lately, or
     * every one as the grid is replaced or goes, and numbers the ship entries.
     */
    public void frame(OcclusionGrid grid, ShipShadows ships, List<? extends DrawnLight> lights, Vec3 camera) {
        frame++;
        partialWritten = false;
        wrappingWritten = false;
        long start = clock.getAsLong();
        frameStart = start;
        if (grid != this.grid) {
            forgetAll();
            this.grid = grid;
        }
        this.ships = grid == null ? null : ships;
        cameraX = (int) Math.floor(camera.x);
        cameraY = (int) Math.floor(camera.y);
        cameraZ = (int) Math.floor(camera.z);
        shipEntries.clear();
        if (grid != null) {
            workOn(lights, camera, start);
            numberShipEntries();
        }
        cost.add(clock.getAsLong() - start);
    }

    /**
     * Works on the volumes due within the budget from {@code start}, those missing first, then the ship volumes of
     * lights in the world, then the nearest; and forgets those of lights not drawn lately.
     */
    private void workOn(List<? extends DrawnLight> lights, Vec3 camera, long start) {
        due.clear();
        for (DrawnLight light : lights) {
            if (light.shadows()) {
                note(light, camera);
            }
        }
        due.sort(Comparator.comparing((Kept k) -> k.shown != null).thenComparing(k -> !k.inShip || k.owner.aboard)
            .thenComparingDouble(k -> k.owner.distance));
        long deadline = start + BUDGET_NANOS;
        int reached = 0;
        while (reached < due.size() && (reached == 0 || clock.getAsLong() < deadline)) {
            work(due.get(reached), deadline);
            reached++;
        }
        atWork = due.size() - reached + (int) due.subList(0, reached).stream().filter(Kept::outOfDate).count();
        forgetUnseen();
    }

    /** Notes a light with shadows drawn this frame, and whether its volumes are due. */
    private void note(DrawnLight light, Vec3 camera) {
        Held h = held.computeIfAbsent(light, unused -> new Held());
        h.light = light;
        h.lastSeen = frame;
        h.lastSeenNanos = frameStart;
        h.distance = distanceFrom(light, camera);
        h.far = h.distance - light.reach() > SHADOWS_REACH;
        h.world.grid = grid;
        h.world.light = light;
        if (!h.far && h.world.due()) {
            due.add(h.world);
        }
        noteShip(h);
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
            h.ship.volume.stop();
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
        if (h.ship.due()) {
            due.add(h.ship);
        }
    }

    /**
     * Works on a volume due until done or {@code deadline}, then shows it, keeping its place in the texture while its
     * size holds; one whose blocks are found as they were is kept, placed now if it waits for a place.
     */
    private void work(Kept k, long deadline) {
        if (!k.outOfDate() && !k.stale()) {
            if (k.homeless != null) {
                rehouse(k);
            }
            return;
        }
        if (!k.volume.working()) {
            k.readFrom = k.grid;
            if (!k.volume.fit(k.light)) {
                release(k);
                k.homeless = null;
                k.unshadowed = true;
                return;
            }
            k.volume.begin(k.grid, k.light.hasFacing());
        }
        if (!k.volume.advance(deadline, clock)) {
            return;
        }
        made++;
        k.version = made;
        k.doneNanos = clock.getAsLong();
        VisibilityVolume v = k.volume;
        Shown worked = new Shown(-1, v.width(), v.height(), v.leastX, v.leastY, v.leastZ, v.sizeX, v.sizeY, v.sizeZ,
            v.columns, packed(v.clearLeast), packed(v.clearMost), v.coloured, v.partial(), v.wrapping());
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

    /** Places every volume shown or waiting for a place again, tallest first, each to be uploaded again. */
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
        placed.sort(Comparator.comparingInt((Kept k) -> k.kept().height()).reversed());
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
                release(h.world);
                release(h.ship);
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
     * Gives up the work under way on a volume whose light has not been drawn of late, letting its buffer go: it is
     * worked out again once its light is drawn, the volume shown until then as it was.
     */
    private static void dropWork(Kept k) {
        if (k.volume.working()) {
            k.volume.stop();
            k.volume.letSpareGo();
            k.readFrom = null;
        }
    }

    /** Lets a volume's spare buffer go once it has rested {@link #SPARE_KEPT_NANOS} since it was last worked out. */
    private void letSpareGoAtRest(Kept k) {
        if (k.doneNanos != 0 && frameStart - k.doneNanos > SPARE_KEPT_NANOS) {
            k.volume.letSpareGo();
        }
    }

    /** Forgets those volumes, giving their places back. */
    private void forget(List<Held> gone) {
        for (Held h : gone) {
            release(h.world);
            release(h.ship);
            held.remove(h.light);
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

    private void forgetAll() {
        held.clear();
        atlas.clear();
        Arrays.fill(planes, null);
        planeCount = 0;
        planesValid = 0;
        maskPlace = -1;
    }

    /** Forgets every volume and the grids they were read from, as the player leaves the level. */
    public void clear() {
        forgetAll();
        grid = null;
        ships = null;
        shipEntries.clear();
    }

    /** The distance from the camera to the nearest point of a light's stretch, in blocks. */
    static double distanceFrom(DrawnLight light, Vec3 camera) {
        return Math.sqrt(light.distanceSquaredTo(camera.x, camera.y, camera.z));
    }

    /**
     * Whether a light of the frame last brought up to date shows nothing yet, as its entries tell the shader: it waits
     * for its first volume, or, aboard a ship, for its first ship volume. A renderer reports it as held back.
     */
    public boolean waiting(DrawnLight light) {
        Held h = grid == null || !light.shadows() ? null : held.get(light);
        if (h == null) {
            return false;
        }
        boolean worldWaits = !h.far && !h.world.unshadowed && h.world.shown == null;
        boolean shipWaits = h.shipEntry >= 0 && h.aboard && h.ship.shown == null;
        return worldWaits || shipWaits;
    }

    /**
     * Writes a light's {@code LuminelShadow} (luminel:occlusion.glsl) for the frame last brought up to date. Two vec4s,
     * the least and most corner of its clear box in blocks from the camera's block, the least's w 1 while the light
     * waits for its first volume; a light drawn without shadows has a box holding every place, one waiting a box
     * holding none. Then an ivec4: the volume's place from the camera's block, ten bits an axis less
     * {@link #ORIGIN_BIAS}, {@link #COLOURED} for a volume holding a colour a cell and {@link #PARTIAL} for one holding
     * blocks filled in part; its size in cells, a byte an
     * axis, slices a row in the top byte; its rectangle's place, {@code x | y << 16}; and its ship entry's number from
     * 1, 0 for none.
     */
    @Override
    public void write(ByteBuffer into, DrawnLight light) {
        Held h = grid == null || !light.shadows() ? null : held.get(light);
        int shipEntry = h == null ? 0 : h.shipEntry + 1;
        if (h == null || h.far || h.world.unshadowed) {
            empty(into, -EVERYWHERE, EVERYWHERE, false, shipEntry);
            return;
        }
        Shown v = h.world.shown;
        if (v == null) {
            empty(into, EVERYWHERE, -EVERYWHERE, true, shipEntry);
            return;
        }
        int offX = v.leastX() - cameraX;
        int offY = v.leastY() - cameraY;
        int offZ = v.leastZ() - cameraZ;
        int most = (1 << ORIGIN_BITS) - 1 - ORIGIN_BIAS;
        if (Math.min(Math.min(offX, offY), offZ) < -ORIGIN_BIAS || Math.max(Math.max(offX, offY), offZ) > most) {
            empty(into, -EVERYWHERE, EVERYWHERE, false, shipEntry);
            return;
        }
        putCorner(into, offX, offY, offZ, v.clearLeast(), 0.5F - NO_SHARE);
        into.putFloat(0F);
        putCorner(into, offX, offY, offZ, v.clearMost(), 0.5F + NO_SHARE);
        into.putFloat(0F);
        into.putInt(offX + ORIGIN_BIAS | offY + ORIGIN_BIAS << ORIGIN_BITS | offZ + ORIGIN_BIAS << 2 * ORIGIN_BITS
            | (v.coloured() ? COLOURED : 0) | (v.partial() ? PARTIAL : 0));
        partialWritten |= v.partial();
        wrappingWritten |= v.wrapping();
        into.putInt(v.packedSize());
        into.putInt(v.place()).putInt(shipEntry);
    }

    /**
     * Writes a corner of the clear box as a place from the camera's block: the volume's offset from it plus the
     * corner's cell, packed a byte an axis, plus {@code within} of a block.
     */
    private static void putCorner(ByteBuffer into, int offX, int offY, int offZ, int cell, float within) {
        into.putFloat(offX + (cell & BYTE_MASK) + within).putFloat(offY + (cell >> BYTE_BITS & BYTE_MASK) + within)
            .putFloat(offZ + (cell >> 2 * BYTE_BITS & BYTE_MASK) + within);
    }

    /**
     * Writes an entry with no volume: its clear box from {@code least} to {@code most} on every axis, whether the
     * light waits for its first volume, and its ship entry's number.
     */
    private static void empty(ByteBuffer into, float least, float most, boolean waiting, int shipEntry) {
        into.putFloat(least).putFloat(least).putFloat(least).putFloat(waiting ? 1F : 0F);
        into.putFloat(most).putFloat(most).putFloat(most).putFloat(0F);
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
            empty(into, EVERYWHERE, -EVERYWHERE, true, 0);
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
        putCell(into, v.clearLeast(), -NO_SHARE);
        into.putFloat(0F);
        putCell(into, v.clearMost(), NO_SHARE);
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

    /** Writes a cell of a clear box, packed a byte an axis, plus {@code within} of a cell. */
    private static void putCell(ByteBuffer into, int cell, float within) {
        into.putFloat((cell & BYTE_MASK) + within).putFloat((cell >> BYTE_BITS & BYTE_MASK) + within)
            .putFloat((cell >> 2 * BYTE_BITS & BYTE_MASK) + within);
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
     * round the camera; the last takes the place of one that left. Then marks the planes due, within the budget.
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
        markPlanes(start);
        maskCost.add(clock.getAsLong() - start);
    }

    /** The plane a light holds, or -1. */
    private int planeOf(DrawnLight light) {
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
        if (plane < 0 && planeCount < ShadowMask.LIGHTS) {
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
     * Brings the mask's planes up to date from {@code start} on: the window kept round the camera, each plane marked
     * again from its light's volume once that has changed and rested, and the planes that hold good noted.
     */
    private void markPlanes(long start) {
        planesValid = 0;
        if (planeCount == 0 || maskPlace < 0 && !placeMask()) {
            return;
        }
        if (mask.follow(cameraX, cameraY, cameraZ)) {
            Arrays.fill(markedFrom, UNMARKED);
            maskUpload = true;
        }
        long deadline = start + MASK_BUDGET_NANOS;
        boolean marked = false;
        for (int plane = 0; plane < planeCount; plane++) {
            long shows = shows(planes[plane]);
            if (shows != UNMARKED && shows != markedFrom[plane] && mayMark(planes[plane], marked, deadline)) {
                mark(plane, shows);
                marked = true;
            }
            planesValid |= shows != UNMARKED && shows == markedFrom[plane] ? 1 << plane : 0;
        }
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
     * Whether a light's plane may be marked now: its volume stands as its entry shows it, not being worked out again
     * nor left half done by work given up, and has rested, and the frame's budget is not spent, the first plane due
     * marked whatever is left.
     */
    private boolean mayMark(DrawnLight light, boolean marked, long deadline) {
        Held h = light.shadows() ? held.get(light) : null;
        if (h == null || h.far || h.world.unshadowed) {
            return true;
        }
        long now = clock.getAsLong();
        return !h.world.volume.working() && h.world.readFrom == h.world.grid && now - h.world.doneNanos >= RESTED_NANOS
            && (!marked || now < deadline);
    }

    /** Marks a plane afresh from the volume its light shows, or leaves it empty for a light showing no shadow. */
    private void mark(int plane, long shows) {
        mask.clear(plane);
        if (shows != NO_SHADOW) {
            VisibilityVolume volume = held.get(planes[plane]).world.volume;
            if (maskScratch[0].length < volume.cells()) {
                maskScratch[0] = new byte[volume.cells()];
                maskScratch[1] = new byte[volume.cells()];
            }
            volume.markShadowed(mask, plane, maskScratch);
        }
        markedFrom[plane] = shows;
        maskUpload = true;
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
                k.volume.texels.duplicate().position(0).limit(bytes));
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

    /** What working out, packing and marking the volumes cost the processor a frame of late, in milliseconds. */
    public double frameMillis() {
        return cost.averageMillis() + maskCost.averageMillis();
    }

    /**
     * What the volumes cost the CPU a frame, and how many are made, held, shown coloured for the frame's lights and
     * in ships, and left to work on, for the renderer's report.
     */
    public String report() {
        int inShips = 0;
        int coloured = 0;
        for (Held h : held.values()) {
            inShips += h.ship.shown == null ? 0 : 1;
            coloured += h.lastSeen == frame && h.world.shown != null && h.world.shown.coloured() ? 1 : 0;
        }
        return String.format(Locale.ROOT, "volumes %.3f ms avg, %.3f ms worst a frame, %d made, %d held, %d coloured,"
            + " %d in ships, %d of %d round the camera masked in %.3f ms avg, %.3f ms worst a frame, %d at work",
            cost.averageMillis(), cost.mostMillis(), made, held.size(), coloured, inShips,
            Integer.bitCount(planesValid), planeCount, maskCost.averageMillis(), maskCost.mostMillis(), atWork);
    }
}

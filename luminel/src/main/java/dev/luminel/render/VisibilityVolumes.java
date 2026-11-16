package dev.luminel.render;

import dev.luminel.lights.DrawnLight;
import dev.luminel.lights.Ship;
import java.nio.ByteBuffer;
import java.util.ArrayList;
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
 * The visibility volumes of the lights with shadows ({@link VisibilityVolume}), as a renderer keeps them in one texture
 * for its light shader: each worked out on the CPU from the grid of blocks that stop light, kept while its light is
 * drawn and for a while after (the volumes of the {@link #MOST_UNSEEN} lights last drawn, for {@link #KEPT_NANOS}, so
 * that a light trading places with others at the backend's cap, or seen again as the camera turns back, shows the
 * volume it had rather than waiting for a new one), and worked out again only when the light moves more than {@link
 * #MOVE_TOLERANCE}, changes its reach or facing, or a block in its box changes, within {@link #BUDGET_NANOS} a frame
 * (the look for a changed block included), volumes missing first, then the nearest the camera; a volume too large for
 * one frame's budget is worked on over several. Meanwhile a light shows the volume it had, or nothing at all while it
 * has had none, so that it never shines through a wall for the frames before its volume is ready. One the texture has
 * no room for leaves its light without shadows until it finds a place, tried each frame. A light is known by its
 * object, which the registry keeps the same from frame to frame.
 *
 * <p>For a renderer drawing ships' shadows, a light that one of Sable's ships may shadow ({@link ShipShadows}) has a
 * second volume, its ship volume: worked out alike in the ship's frame, from the ship's grid ({@link ShipGrid}) round
 * the light's place in the ship's plot, which the shader multiplies in. A light aboard the ship stands still in that
 * frame, so its ship volume is worked out once; a light in the world near a ship moves in it as the ship moves, so its
 * ship volume is worked out again, the one it had moving with the hull meanwhile, as the shader places it by the ship's
 * pose each frame. A light aboard is not shown until its ship volume is ready; a light in the world is shown without
 * the ship's shadow until then. Both kinds share the texture and the budget: volumes missing first, then the ship
 * volumes of lights in the world, then the nearest.
 *
 * <p>For each light the renderer writes an entry into a uniform block of its own beside the lights', which the shader
 * reads as a {@code LuminelShadow} (luminel:occlusion.glsl), two vec4s and an ivec4: first the least and then the most
 * corner of its clear box, the blocks round the light that all see the whole of it, as places in blocks from the
 * corner of the camera's block, the first's fourth float 1 while the light waits for its first volume
 * (and a box holding no place), so that a pixel whose place lies within that box needs nothing more, and a light
 * without shadows (it asks for none, reaches no nearer the camera than shadows do, or is too large to work out or to
 * find room for) has a box holding every place; then where the volume's box lies from the camera's block, ten bits an
 * axis less {@link #ORIGIN_BIAS}; its size in cells, a byte an axis, with how many slices each row of its rectangle
 * holds in the top byte; its rectangle's place in the texture, x and y in sixteen bits each; and its ship entry's
 * number counted from 1, or 0 for none.
 *
 * <p>The ship entries go into a fifth block ({@link #writeShipEntries}), at most {@link #MOST_SHIP_ENTRIES} a frame,
 * the nearest lights' first, which the shader reads as a {@code LuminelShipShadow}, five vec4s and an ivec4: three
 * rows of the matrix taking a place, in blocks from the corner of the camera's block, to the ship volume's cells,
 * counted from the middle of its least, composed each frame by the ship's pose in doubles so that no float holds a
 * coordinate of the plot; the least and the most corner of its clear box in those cells, the first's fourth float 1
 * while a light aboard waits for its first ship volume; then its size and slices a row, as a world entry has them, and
 * its rectangle's place.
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
     * How little of a share the filter may give a cell before the cell counts as left out of the eight round a place,
     * for the clear box, as luminel:occlusion.glsl reads it: a place a float's rounding past a cell's middle, as one
     * read half a block off a block's face is, gives the cell beyond nothing an 8-bit filter keeps.
     */
    static final float NO_SHARE = 1F / 256;
    /** A clear box's corner far enough out to hold every place, or none. */
    static final float EVERYWHERE = 1e30F;
    /**
     * The time a frame may spend working volumes out, in nanoseconds: a millisecond. The first volume due always gets
     * on by a few hundred cells, however little is left.
     */
    static final long BUDGET_NANOS = 1_000_000L;
    /** How far a light may move, in blocks, before its volume is worked out again. */
    static final double MOVE_TOLERANCE = 1.0 / 8;
    /**
     * How long a volume is kept after its light was last drawn, in nanoseconds: half a minute, long enough for a
     * light that left the frame's choice to come back to it, after which a light taken away for good gives its
     * memory up.
     */
    static final long KEPT_NANOS = 30_000_000_000L;
    /**
     * The most volumes kept for lights not drawn this frame, the longest unseen forgotten first: as many again as a
     * frame draws at most, which bounds what the lights passing through the frame's choice hold in the texture.
     */
    static final int MOST_UNSEEN = LightBlocks.MAX_LIGHTS;
    /**
     * How far from the camera shadows reach, in blocks, where the shader has faded them out: a light reaching no
     * nearer needs no volume.
     */
    static final double SHADOWS_REACH = 48;
    /** What a box's place from the camera's block is shifted by to fit ten bits an axis. */
    static final int ORIGIN_BIAS = 512;
    private static final int ORIGIN_BITS = 10;
    /** How far each byte of an entry's packed sizes and cells is shifted, and a byte's bits. */
    private static final int BYTE_BITS = 8;
    private static final int BYTE_MASK = 0xFF;
    /** How far a rectangle's y is shifted in its place. */
    private static final int HALF_BITS = 16;
    /** How many frames the report averages the CPU's time over. */
    private static final int TIMED_FRAMES = 64;
    private static final double NANOS_PER_MILLI = 1e6;
    /** The rows of a ship entry's matrix: x, y and z of a cell. */
    private static final int MATRIX_ROWS = 3;

    /** The clock the budget is kept by, in nanoseconds. */
    private final LongSupplier clock;
    private final Map<DrawnLight, Held> held = new IdentityHashMap<>();
    private final VisibilityAtlas atlas = new VisibilityAtlas();
    private final List<Kept> due = new ArrayList<>();
    /** The lights given a ship entry this frame, in the entries' order. */
    private final List<Held> shipEntries = new ArrayList<>();
    /** The volumes kept of lights not drawn this frame, gathered each frame. */
    private final List<Held> unseen = new ArrayList<>();
    private final long[] frameNanos = new long[TIMED_FRAMES];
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
     * A volume as the shader is shown it: its rectangle's place in the texture, as {@code x | y << 16}, and size; its
     * box's least cell in the blocks of its grid, its size in cells and its slices a row; and its clear box's least
     * and most cells, packed a byte an axis.
     */
    private record Shown(int place, int width, int height, int leastX, int leastY, int leastZ, int sizeX, int sizeY,
        int sizeZ, int columns, int clearLeast, int clearMost) {
        /** The same volume at another place in the texture. */
        Shown at(int moved) {
            return new Shown(moved, width, height, leastX, leastY, leastZ, sizeX, sizeY, sizeZ, columns, clearLeast,
                clearMost);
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

    /**
     * Brings the volumes of a frame's lights up to date, from the grid the frame hands over, without ships' shadows,
     * as {@link #frame(OcclusionGrid, ShipShadows, List, Vec3)} does with none.
     */
    public void frame(OcclusionGrid grid, List<? extends DrawnLight> lights, Vec3 camera) {
        frame(grid, null, lights, camera);
    }

    /**
     * Brings the volumes of a frame's lights up to date, from the grid the frame hands over and, for the lights a ship
     * may shadow, that ship's grid ({@code ships}, null for no ships' shadows): works on those due within the budget,
     * forgets those whose lights have not been drawn lately, or all of them as the grid changes for another, or goes,
     * as shadows stop; and numbers the ship entries.
     */
    public void frame(OcclusionGrid grid, ShipShadows ships, List<? extends DrawnLight> lights, Vec3 camera) {
        frame++;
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
        frameNanos[(int) (frame % TIMED_FRAMES)] = clock.getAsLong() - start;
    }

    /** Works on the volumes due, within the budget from {@code start}, and forgets those of lights not drawn lately. */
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
        for (int at = 0; at < due.size() && (at == 0 || clock.getAsLong() < deadline); at++) {
            work(due.get(at), deadline);
        }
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
     * Works on a volume due until it is done or the deadline has passed, beginning afresh unless work is under way, and
     * once done finds it a place in the texture, keeping the place while the size holds, and shows it; one whose blocks
     * are found as they were is kept, given a place now if it waits for one and there is room.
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
        VisibilityVolume v = k.volume;
        Shown worked = new Shown(-1, v.width(), v.height(), v.leastX, v.leastY, v.leastZ, v.sizeX, v.sizeY, v.sizeZ,
            v.columns, packed(v.clearLeast), packed(v.clearMost));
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
     * Finds a volume worked out a place in the texture: beside those shown if there is room, else packing every volume
     * shown or waiting for a place again from the top, growing the texture while a light drawn this frame is left
     * without one, and at its largest forgetting the volumes of lights not drawn this frame. One still without a place
     * is tried again each frame its light is drawn, and at every packing.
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
     * Tries a volume waiting for a place again: as one newly worked out while the texture can grow or holds volumes
     * of lights not drawn this frame to forget, else only where there is room beside those shown, so that a full
     * texture is not packed again every frame.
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
     * Forgets the volumes of lights not drawn for {@link #KEPT_NANOS}, and of those unseen the longest beyond
     * {@link #MOST_UNSEEN}, giving their places back.
     */
    private void forgetUnseen() {
        unseen.clear();
        Iterator<Held> all = held.values().iterator();
        while (all.hasNext()) {
            Held h = all.next();
            if (h.lastSeen == frame) {
                continue;
            }
            if (frameStart - h.lastSeenNanos > KEPT_NANOS) {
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
        double alongX = light.x2() - light.x1();
        double alongY = light.y2() - light.y1();
        double alongZ = light.z2() - light.z1();
        double lengthSquared = alongX * alongX + alongY * alongY + alongZ * alongZ;
        double t = 0;
        if (lengthSquared > 0) {
            t = ((camera.x - light.x1()) * alongX + (camera.y - light.y1()) * alongY
                + (camera.z - light.z1()) * alongZ) / lengthSquared;
            t = Math.min(Math.max(t, 0), 1);
        }
        double dx = light.x1() + alongX * t - camera.x;
        double dy = light.y1() + alongY * t - camera.y;
        double dz = light.z1() + alongZ * t - camera.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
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
     * Writes a light's entry in the shadows' block, from the buffer's position on, for the frame last brought up to
     * date: as the class says.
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
        into.putInt(offX + ORIGIN_BIAS | offY + ORIGIN_BIAS << ORIGIN_BITS | offZ + ORIGIN_BIAS << 2 * ORIGIN_BITS);
        into.putInt(v.packedSize());
        into.putInt(v.place()).putInt(shipEntry);
    }

    /**
     * Writes a corner of the clear box as a place from the camera's block: the volume's least cell from that block,
     * plus the corner's cell, a byte an axis, plus {@code within} of a block, where the cell's middle lies give or take
     * what the filter leaves out.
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
     * Writes the ship entries numbered for the frame last brought up to date, from the buffer's position on, as the
     * class says; how many it wrote.
     */
    public int writeShipEntries(ByteBuffer into) {
        for (Held h : shipEntries) {
            writeShipEntry(into, h);
        }
        return shipEntries.size();
    }

    /**
     * Writes a light's ship entry: the rows of the matrix taking a place from the camera's block to its ship volume's
     * cells by its ship's pose this frame, its clear box in those cells and its size and place; for a light aboard
     * waiting for its first ship volume, a clear box holding no place and a 1 saying it waits.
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
        into.putInt(v.packedSize()).putInt(v.place()).putInt(0).putInt(0);
    }

    /** Writes a cell of a clear box, packed a byte an axis, plus {@code within} of a cell. */
    private static void putCell(ByteBuffer into, int cell, float within) {
        into.putFloat((cell & BYTE_MASK) + within).putFloat((cell >> BYTE_BITS & BYTE_MASK) + within)
            .putFloat((cell >> 2 * BYTE_BITS & BYTE_MASK) + within);
    }

    /**
     * Writes into {@code into}, and gives, the transform taking a place, in blocks from the corner of the camera's
     * block, to a ship volume's cells, counted from the middle of its least cell: into the world by the camera's
     * block, back into the ship's plot by its transform from the world, and from the volume's least cell. Composed in
     * doubles, the plot's coordinates of 20 million blocks cancel out, leaving numbers a float holds to well under a
     * thousandth of a cell.
     */
    static Matrix4d placeToCells(Matrix4dc worldToPlot, int cameraX, int cameraY, int cameraZ, int leastX, int leastY,
        int leastZ, Matrix4d into) {
        return into.set(worldToPlot).translate(cameraX, cameraY, cameraZ)
            .translateLocal(-leastX - 0.5, -leastY - 0.5, -leastZ - 0.5);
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
    }

    /**
     * What the volumes cost the CPU, for the renderer's report: the average and worst time a frame over the last
     * {@link #TIMED_FRAMES} frames, how many volumes have been worked out, how many lights' are held and how many of
     * them hold a ship volume shown.
     */
    public String report() {
        long sum = 0;
        long worst = 0;
        int frames = (int) Math.min(frame, TIMED_FRAMES);
        for (int at = 0; at < frames; at++) {
            sum += frameNanos[at];
            worst = Math.max(worst, frameNanos[at]);
        }
        int inShips = 0;
        for (Held h : held.values()) {
            inShips += h.ship.shown == null ? 0 : 1;
        }
        double average = frames == 0 ? 0 : sum / (double) frames / NANOS_PER_MILLI;
        return String.format(Locale.ROOT, "volumes %.3f ms avg, %.3f ms worst a frame, %d made, %d held, %d in ships",
            average, worst / NANOS_PER_MILLI, made, held.size(), inShips);
    }
}

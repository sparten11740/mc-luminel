package dev.luminel.render;

import dev.luminel.backend.DrawnLight;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.LongSupplier;
import net.minecraft.world.phys.Vec3;

/**
 * The visibility volumes of the lights with shadows ({@link VisibilityVolume}), as a renderer keeps them in one texture
 * for its light shader: each worked out on the CPU from the grid of blocks that stop light, kept while its light is
 * drawn, and worked out again only when the light moves more than {@link #MOVE_TOLERANCE}, changes its reach or
 * facing, or a block in its box changes, within {@link #BUDGET_NANOS} a frame, lights without a volume first, then the
 * nearest the camera; a volume too large for one frame's budget is worked on over several. Meanwhile a light shows the
 * volume it had, or nothing at all while it has had none, so that it never shines through a wall for the frames before
 * its volume is ready. A light is known by its object, which the registry keeps the same from frame to frame.
 *
 * <p>For each light the renderer writes an entry into a uniform block of its own beside the lights', which the shader
 * reads as a {@code LuminelShadow} (luminel:occlusion.glsl), two vec4s and an ivec4: first the least and then the most
 * corner of its clear box, the blocks round the light that all see the whole of it, as places in blocks from the
 * corner of the camera's block, the first's fourth float 1 while the light waits for its first volume
 * (and a box holding no place), so that a pixel whose place lies within that box needs nothing more, and a light
 * without shadows (it asks for none, reaches no nearer the camera than shadows do, or is too large to work out or to
 * find room for) has a box holding every place; then where the volume's box lies from the camera's block, ten bits an
 * axis less {@link #ORIGIN_BIAS}; its size in cells, a byte an axis, with how many slices each row of its rectangle
 * holds in the top byte; its rectangle's place in the texture, x and y in sixteen bits each; and 0.
 */
public final class VisibilityVolumes implements LightBlocks.ShadowEntries {
    /** A light's entry in the shadows' uniform block: two vec4s and an ivec4. */
    public static final int ENTRY_BYTES = 48;
    /** The shadows' uniform block, room for {@link LightBlocks#MAX_LIGHTS}. */
    public static final int BLOCK_BYTES = ENTRY_BYTES * LightBlocks.MAX_LIGHTS;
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
    /** How many frames a volume is kept after its light was last drawn. */
    static final long KEPT_FRAMES = 120;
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

    /** The clock the budget is kept by, in nanoseconds. */
    private final LongSupplier clock;
    private final Map<DrawnLight, Held> held = new IdentityHashMap<>();
    private final VisibilityAtlas atlas = new VisibilityAtlas();
    private final List<Held> due = new ArrayList<>();
    private final long[] frameNanos = new long[TIMED_FRAMES];
    private OcclusionGrid grid;
    /** The block the frame's camera is in, which the entries' places are counted from. */
    private int cameraX;
    private int cameraY;
    private int cameraZ;
    private long frame;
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
     * box's least cell in world blocks, its size in cells and its slices a row; and its clear box's least and most
     * cells, packed a byte an axis.
     */
    private record Shown(int place, int width, int height, int leastX, int leastY, int leastZ, int sizeX, int sizeY,
        int sizeZ, int columns, int clearLeast, int clearMost) {
        /** The same volume at another place in the texture. */
        Shown at(int moved) {
            return new Shown(moved, width, height, leastX, leastY, leastZ, sizeX, sizeY, sizeZ, columns, clearLeast,
                clearMost);
        }
    }

    /** A light's volume as kept: the one being worked on, the one shown, if any, and how the light stands. */
    private static final class Held {
        final VisibilityVolume volume = new VisibilityVolume();
        DrawnLight light;
        Shown shown;
        /** Whether the light has no shadows: too large to work out, or no room in the texture. */
        boolean unshadowed;
        /** Whether the light reaches no nearer the camera than shadows reach. */
        boolean far;
        /** Whether the shown volume waits to be uploaded. */
        boolean upload;
        long lastSeen;
        double distance;
    }

    /**
     * Brings the volumes of a frame's lights up to date, from the grid the frame hands over: works on those due within
     * the budget, and forgets those whose lights have not been drawn lately, or all of them as the grid changes for
     * another, or goes, as shadows stop.
     */
    public void frame(OcclusionGrid grid, List<? extends DrawnLight> lights, Vec3 camera) {
        frame++;
        long start = clock.getAsLong();
        if (grid != this.grid) {
            forgetAll();
            this.grid = grid;
        }
        cameraX = (int) Math.floor(camera.x);
        cameraY = (int) Math.floor(camera.y);
        cameraZ = (int) Math.floor(camera.z);
        if (grid != null) {
            workOn(lights, camera, start);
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
        due.sort(Comparator.comparing((Held h) -> h.shown != null).thenComparingDouble(h -> h.distance));
        long deadline = start + BUDGET_NANOS;
        for (int at = 0; at < due.size() && (at == 0 || clock.getAsLong() < deadline); at++) {
            work(due.get(at), deadline);
        }
        forgetUnseen();
    }

    /** Notes a light with shadows drawn this frame, and whether its volume is due. */
    private void note(DrawnLight light, Vec3 camera) {
        Held h = held.computeIfAbsent(light, unused -> new Held());
        h.light = light;
        h.lastSeen = frame;
        h.distance = distanceFrom(light, camera);
        h.far = h.distance - light.reach() > SHADOWS_REACH;
        if (!h.far && (h.volume.working() || !h.volume.fits(light, MOVE_TOLERANCE)
            || h.shown != null && h.volume.stale(grid))) {
            due.add(h);
        }
    }

    /**
     * Works on a light's volume until it is done or the deadline has passed, beginning afresh unless work is under
     * way, and once done finds it a place in the texture, keeping the place while the size holds, and shows it.
     */
    private void work(Held h, long deadline) {
        if (!h.volume.working()) {
            if (!h.volume.fit(h.light)) {
                release(h);
                h.unshadowed = true;
                return;
            }
            h.volume.begin(grid, h.light.hasFacing());
        }
        if (!h.volume.advance(deadline, clock)) {
            return;
        }
        made++;
        VisibilityVolume v = h.volume;
        int place = h.shown == null ? -1 : h.shown.place();
        if (h.shown == null || h.shown.width() != v.width() || h.shown.height() != v.height()) {
            release(h);
            place = placeFor(v.width(), v.height());
        }
        h.unshadowed = place < 0;
        h.shown = place < 0 ? null : new Shown(place, v.width(), v.height(), v.leastX, v.leastY, v.leastZ, v.sizeX,
            v.sizeY, v.sizeZ, v.columns, packed(v.clearLeast), packed(v.clearMost));
        h.upload = true;
    }

    /** A cell's coordinates packed a byte an axis. */
    private static int packed(int[] cell) {
        return cell[0] | cell[1] << BYTE_BITS | cell[2] << 2 * BYTE_BITS;
    }

    /**
     * A place for a rectangle in the texture, packing every volume shown again from the top when there is no room, and
     * growing the texture when that leaves none; -1 when the largest texture has no room for it.
     */
    private int placeFor(int width, int height) {
        int place = atlas.place(width, height);
        while (place < 0) {
            repack();
            place = atlas.place(width, height);
            if (place >= 0 || !atlas.grow()) {
                break;
            }
            repack();
            place = atlas.place(width, height);
        }
        return place;
    }

    /** Places every volume shown again, tallest first, each to be uploaded again. */
    private void repack() {
        atlas.clear();
        List<Held> placed = new ArrayList<>();
        for (Held h : held.values()) {
            if (h.shown != null) {
                placed.add(h);
            }
        }
        placed.sort(Comparator.comparingInt((Held h) -> h.shown.height()).reversed());
        for (Held h : placed) {
            int place = atlas.place(h.shown.width(), h.shown.height());
            h.unshadowed = place < 0;
            h.shown = place < 0 ? null : h.shown.at(place);
            h.upload = true;
        }
    }

    /** Gives a light's place in the texture back, showing nothing for it until its volume is placed again. */
    private void release(Held h) {
        if (h.shown != null) {
            atlas.free(h.shown.place());
            h.shown = null;
        }
    }

    /** Forgets the volumes of lights not drawn for {@link #KEPT_FRAMES}, giving their places back. */
    private void forgetUnseen() {
        Iterator<Held> all = held.values().iterator();
        while (all.hasNext()) {
            Held h = all.next();
            if (frame - h.lastSeen > KEPT_FRAMES) {
                release(h);
                all.remove();
            }
        }
    }

    private void forgetAll() {
        held.clear();
        atlas.clear();
    }

    /** The distance from the camera to the nearest point of a light's stretch, in blocks. */
    private static double distanceFrom(DrawnLight light, Vec3 camera) {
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
     * Writes a light's entry in the shadows' block, from the buffer's position on, for the frame last brought up to
     * date: as the class says.
     */
    @Override
    public void write(ByteBuffer into, DrawnLight light) {
        Held h = grid == null || !light.shadows() ? null : held.get(light);
        if (h == null || h.far || h.unshadowed) {
            empty(into, -EVERYWHERE, EVERYWHERE, false);
            return;
        }
        Shown v = h.shown;
        if (v == null) {
            empty(into, EVERYWHERE, -EVERYWHERE, true);
            return;
        }
        int offX = v.leastX() - cameraX;
        int offY = v.leastY() - cameraY;
        int offZ = v.leastZ() - cameraZ;
        int most = (1 << ORIGIN_BITS) - 1 - ORIGIN_BIAS;
        if (Math.min(Math.min(offX, offY), offZ) < -ORIGIN_BIAS || Math.max(Math.max(offX, offY), offZ) > most) {
            empty(into, -EVERYWHERE, EVERYWHERE, false);
            return;
        }
        putCorner(into, offX, offY, offZ, v.clearLeast(), 0.5F - NO_SHARE);
        into.putFloat(0F);
        putCorner(into, offX, offY, offZ, v.clearMost(), 0.5F + NO_SHARE);
        into.putFloat(0F);
        into.putInt(offX + ORIGIN_BIAS | offY + ORIGIN_BIAS << ORIGIN_BITS | offZ + ORIGIN_BIAS << 2 * ORIGIN_BITS);
        into.putInt(v.sizeX() | v.sizeY() << BYTE_BITS | v.sizeZ() << 2 * BYTE_BITS | v.columns() << 3 * BYTE_BITS);
        into.putInt(v.place()).putInt(0);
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
     * Writes an entry with no volume: its clear box from {@code least} to {@code most} on every axis, and whether the
     * light waits for its first volume.
     */
    private static void empty(ByteBuffer into, float least, float most, boolean waiting) {
        into.putFloat(least).putFloat(least).putFloat(least).putFloat(waiting ? 1F : 0F);
        into.putFloat(most).putFloat(most).putFloat(most).putFloat(0F);
        into.putInt(0).putInt(0).putInt(0).putInt(0);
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
            if (h.upload && h.shown != null) {
                Shown v = h.shown;
                int bytes = v.width() * v.height() * VisibilityVolume.TEXEL_BYTES;
                upload.rectangle(v.place() & (1 << HALF_BITS) - 1, v.place() >>> HALF_BITS, v.width(), v.height(),
                    h.volume.texels.duplicate().position(0).limit(bytes));
            }
            h.upload = false;
        }
    }

    /** Has every volume shown uploaded again, as into a texture made anew. */
    public void uploadAllAgain() {
        for (Held h : held.values()) {
            h.upload = true;
        }
    }

    /**
     * What the volumes cost the CPU, for the renderer's report: the average and worst time a frame over the last
     * {@link #TIMED_FRAMES} frames, how many volumes have been worked out and how many are held.
     */
    public String report() {
        long sum = 0;
        long worst = 0;
        int frames = (int) Math.min(frame, TIMED_FRAMES);
        for (int at = 0; at < frames; at++) {
            sum += frameNanos[at];
            worst = Math.max(worst, frameNanos[at]);
        }
        double average = frames == 0 ? 0 : sum / (double) frames / NANOS_PER_MILLI;
        return String.format(Locale.ROOT, "volumes %.3f ms avg, %.3f ms worst a frame, %d made, %d held", average,
            worst / NANOS_PER_MILLI, made, held.size());
    }
}

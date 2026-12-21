package dev.luminel.render;

import dev.luminel.lights.BlockCells;
import dev.luminel.lights.DrawnLight;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * The blocks the frame's lights placed standing in lie in, for the light shader to tell the face of a light's own block
 * once a pixel (light_blocks.glsl's {@code luminelOwnBlock}) rather than for each light of its walk. Built each frame
 * the stand-in shader draws, from the lights written at the ends they are drawn at, so it follows a light moved, held
 * or fading as the lights' block does; each light's blocks kept while its ends stay. A table of keys after the tiles'
 * rows in their texture, a texel a key, low byte in red: a key's slot found by a hash of it, the next taken on where
 * that is full, and 0 for none.
 */
final class OwnBlocks {
    /** How far inside a block a light must lie to be in it, in blocks, so a strip lying on a wall is in neither. */
    static final double IN_BLOCK = 1.0 / 64;
    /**
     * How near a side of its block a light lies behind a thin model's face before that side, in blocks: the step back
     * by which the shader finds a face's block, past which that step and a thin model's find the same one.
     */
    static final double BEHIND = 1.0 / 16;
    /**
     * A key's kinds: a light lies in the block; and lies in it behind a face before a side, from this on by side, as
     * the shader numbers faces: down, up, north, south, west, east.
     */
    static final int LIES_IN = 1;
    static final int BEHIND_SIDE = 2;
    /** How far from the camera's block a block is keyed, in blocks: x and z from -512 to 511, y from -256 to 255. */
    static final int ACROSS = 512;
    static final int UP_DOWN = 256;
    /** The bits of a key's x and z, its y, and where its y, z and kind lie. */
    private static final int ACROSS_BITS = 10;
    private static final int Z_SHIFT = ACROSS_BITS;
    private static final int Y_SHIFT = 2 * ACROSS_BITS;
    private static final int KIND_SHIFT = 29;
    /** The multiplier of a key's hash: 2^32 over the golden ratio, odd. */
    private static final int HASH = 0x9E3779B1;
    /**
     * How many slots the table has at least for each key, so a key absent is told after a read or two; the most it
     * has, 512 rows of the tiles' texture; and so the most keys it holds, those of the lights written first, the rest,
     * the least by the cap's ranking, dropped. Fuller, a key absent would walk a long run of slots in every pixel.
     */
    private static final int SLOTS_A_KEY = 4;
    private static final int MOST_SLOTS = 1 << 17;
    private static final int MOST_KEYS = MOST_SLOTS / SLOTS_A_KEY;
    /** The world's axes in a stretch's ends: x, y, z, and the side each axis's low side is. */
    private static final int AXES = 3;
    private static final int[] LOW_SIDE = {4, 0, 2};
    /** No blocks. */
    private static final int[] NONE = {};

    /** A frame's lights as written, each handed with its ends as drawn ({@link LightBlocks#forEachWritten}). */
    @FunctionalInterface
    interface Written {
        void forEach(BiConsumer<DrawnLight, double[]> drawnAt);
    }

    /**
     * A light's blocks at the ends it was last drawn at, where the share of it from {@code from} to {@code until} lies
     * round the camera's block as keyed: x, y, z and its kinds' bits, four ints a block.
     */
    private record Lain(double[] ends, double from, double until, int[] blocks) {
        boolean lies(double[] at, double[] share) {
            return Arrays.equals(ends, at) && from == share[0] && until == share[1];
        }
    }

    /** Each light's blocks as last drawn, and those of the lights taken this frame. */
    private Map<DrawnLight, Lain> lain = new IdentityHashMap<>();
    private Map<DrawnLight, Lain> lainNow = new IdentityHashMap<>();
    private final IntArrayList keys = new IntArrayList();
    private int[] table = new int[0];
    private int slots;
    private int mostProbes;
    /** The frame's clip box, and the interval clipped afresh for each light. */
    private final double[] clipLow = new double[AXES];
    private final double[] clipHigh = new double[AXES];
    private final double[] clipped = new double[2];
    private int cameraX;
    private int cameraY;
    private int cameraZ;

    /** The key of a block, by its offset from the camera's block, and a kind; 0 is none, as a kind is at least 1. */
    static int key(int x, int y, int z, int kind) {
        return kind << KIND_SHIFT | (y + UP_DOWN) << Y_SHIFT | (z + ACROSS) << Z_SHIFT | x + ACROSS;
    }

    /** The slot a key is looked for at first, in a table of that many slots, a power of two. */
    static int home(int key, int slots) {
        int mixed = key * HASH;
        return (mixed ^ mixed >>> (Integer.SIZE / 2)) & (slots - 1);
    }

    /** Whether a block, by its offset from the camera's block, is keyed. */
    static boolean keyed(int x, int y, int z) {
        return x >= -ACROSS && x < ACROSS && z >= -ACROSS && z < ACROSS && y >= -UP_DOWN && y < UP_DOWN;
    }

    /**
     * Takes the frame's lights as written, from a camera there in world blocks: the table holds every block a light
     * placed standing in among them lies in, at the ends it is drawn at.
     */
    void frame(Written written, double x, double y, double z) {
        cameraX = (int) Math.floor(x);
        cameraY = (int) Math.floor(y);
        cameraZ = (int) Math.floor(z);
        clipLow[0] = cameraX - ACROSS;
        clipLow[1] = cameraY - UP_DOWN;
        clipLow[2] = cameraZ - ACROSS;
        clipHigh[0] = cameraX + ACROSS;
        clipHigh[1] = cameraY + UP_DOWN;
        clipHigh[2] = cameraZ + ACROSS;
        keys.clear();
        written.forEach(this::add);
        Map<DrawnLight, Lain> before = lain;
        lain = lainNow;
        lainNow = before;
        lainNow.clear();
        lay();
    }

    /** Leaves the table empty, for a frame the stand-in shader does not draw, and forgets every light's blocks. */
    void none() {
        slots = 0;
        mostProbes = 0;
        lain.clear();
    }

    /** The table's slots this frame, a power of two and a row of the tiles' texture at least, or 0 for none. */
    int slots() {
        return slots;
    }

    /**
     * The step putting a frame's kept pixels together at half the resolution: the composite letting go a light's own
     * block's where the table holds any and the skip is on, else the lean one, which would let none go either.
     */
    DepthGpu.HalfStep composite(boolean skipOn) {
        return skipOn && slots > 0 ? DepthGpu.HalfStep.OWN_SKIP_COMPOSITE : DepthGpu.HalfStep.COMPOSITE;
    }

    /** The most probes any key takes from its slot, the one it lies at counted. */
    int mostProbes() {
        return mostProbes;
    }

    /** The rows of the tiles' texture the table takes. */
    int rows() {
        return slots / TiledLights.WIDTH;
    }

    /** Whether the table holds a block, by its offset from the camera's block, with a kind, as the shader looks. */
    boolean holds(int x, int y, int z, int kind) {
        if (slots == 0 || !keyed(x, y, z)) {
            return false;
        }
        int key = key(x, y, z, kind);
        int slot = home(key, slots);
        for (int probe = 0; probe < mostProbes && table[slot] != 0; probe++) {
            if (table[slot] == key) {
                return true;
            }
            slot = (slot + 1) & (slots - 1);
        }
        return false;
    }

    /**
     * Writes the frame block's last three ints: the row of the tiles' texture the table starts at, {@code firstRow},
     * past the tiles' ({@link TiledLights#rows}), its slots and the most probes a key takes.
     */
    void writeFrame(ByteBuffer into, int firstRow) {
        into.putInt(firstRow).putInt(slots).putInt(mostProbes);
    }

    /** Writes the table's texels from the buffer's position on, after the tiles' rows; how many rows they are. */
    int writeTexture(ByteBuffer into) {
        into.slice().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().put(table, 0, slots);
        into.position(into.position() + slots * TiledLights.TEXEL_BYTES);
        return rows();
    }

    /** Keys a light's blocks, if it is placed standing in off a ship, drawn at those ends. */
    private void add(DrawnLight light, double[] ends) {
        if (!light.placedStandingIn() || light.ship() != null) {
            return;
        }
        clipped[0] = 0;
        clipped[1] = 1;
        boolean keyed = clip(ends, clipped, clipLow, clipHigh);
        Lain blocks = lain.get(light);
        if (blocks == null || !blocks.lies(ends, clipped)) {
            int[] covered = keyed ? blocksOf(ends, clipped[0], clipped[1]) : NONE;
            blocks = new Lain(ends.clone(), clipped[0], clipped[1], covered);
        }
        lainNow.put(light, blocks);
        int[] at = blocks.blocks();
        for (int block = 0; block < at.length; block += AXES + 1) {
            addKeys(at[block] - cameraX, at[block + 1] - cameraY, at[block + 2] - cameraZ, at[block + AXES]);
        }
    }

    /** Keys a block, by its offset from the camera's block, with each kind its bits hold, the lowest for kind 1. */
    private void addKeys(int x, int y, int z, int kinds) {
        if (!keyed(x, y, z)) {
            return;
        }
        for (int bits = kinds; bits != 0; bits &= bits - 1) {
            keys.add(key(x, y, z, Integer.numberOfTrailingZeros(bits) + LIES_IN));
        }
    }

    /**
     * Lays the first {@link #MOST_KEYS} keys out in a table of at least {@link #SLOTS_A_KEY} slots a key, a power of
     * two and a row at least.
     */
    private void lay() {
        int held = Math.min(keys.size(), MOST_KEYS);
        slots = held == 0 ? 0 : Math.clamp(Integer.highestOneBit(held * SLOTS_A_KEY - 1) << 1, TiledLights.WIDTH,
            MOST_SLOTS);
        if (table.length < slots) {
            table = new int[slots];
        }
        Arrays.fill(table, 0, slots, 0);
        mostProbes = 0;
        int laid = 0;
        for (int at = 0; at < keys.size() && laid < MOST_KEYS; at++) {
            laid += put(keys.getInt(at)) ? 1 : 0;
        }
    }

    /** Puts a key in its slot or the first free one after, unless it is there already; whether it was not. */
    private boolean put(int key) {
        int slot = home(key, slots);
        int probes = 1;
        while (table[slot] != 0 && table[slot] != key) {
            slot = (slot + 1) & (slots - 1);
            probes++;
        }
        boolean added = table[slot] == 0;
        table[slot] = key;
        mostProbes = Math.max(mostProbes, probes);
        return added;
    }

    /**
     * The blocks a stretch's share from {@code from} to {@code until} lies in, its ends given as x, y, z twice in level
     * blocks: four ints each, x, y, z and its kinds' bits, bit 0 for lying in it and bit 1 + a side for lying in it
     * {@link #BEHIND} or nearer that side.
     */
    static int[] blocksOf(double[] ends, double from, double until) {
        double length = Math.sqrt(square(ends[3] - ends[0]) + square(ends[4] - ends[1]) + square(ends[5] - ends[2]));
        IntArrayList blocks = new IntArrayList();
        int pieces = Math.max(1, (int) Math.ceil(length * (until - from)));
        for (long block : candidates(ends, from, until, pieces)) {
            int[] at = {BlockCells.x(block), BlockCells.y(block), BlockCells.z(block)};
            int kinds = kinds(ends, from, until, at);
            if (kinds != 0) {
                blocks.addElements(blocks.size(), new int[] {at[0], at[1], at[2], kinds});
            }
        }
        return blocks.toIntArray();
    }

    /** The blocks some piece of a stretch's share, in {@code pieces} pieces of a block at most, passes within. */
    private static LongLinkedOpenHashSet candidates(double[] ends, double from, double until, int pieces) {
        LongLinkedOpenHashSet blocks = new LongLinkedOpenHashSet();
        int[] least = new int[AXES];
        int[] most = new int[AXES];
        for (int piece = 0; piece < pieces; piece++) {
            double first = from + (until - from) * piece / pieces;
            double last = from + (until - from) * (piece + 1) / pieces;
            for (int axis = 0; axis < AXES; axis++) {
                double one = ends[axis] + (ends[axis + AXES] - ends[axis]) * first;
                double other = ends[axis] + (ends[axis + AXES] - ends[axis]) * last;
                least[axis] = (int) Math.floor(Math.min(one, other));
                most[axis] = (int) Math.floor(Math.max(one, other));
            }
            addBox(least, most, blocks);
        }
        return blocks;
    }

    /** Adds the blocks of a box, from its least block to its most. */
    private static void addBox(int[] least, int[] most, LongLinkedOpenHashSet blocks) {
        for (int x = least[0]; x <= most[0]; x++) {
            for (int y = least[1]; y <= most[1]; y++) {
                addColumn(x, y, least[2], most[2], blocks);
            }
        }
    }

    /** Adds the blocks of a column along z, from {@code leastZ} to {@code mostZ}. */
    private static void addColumn(int x, int y, int leastZ, int mostZ, LongLinkedOpenHashSet blocks) {
        for (int z = leastZ; z <= mostZ; z++) {
            blocks.add(BlockCells.of(x, y, z));
        }
    }

    /**
     * A block's kinds' bits for a stretch's share from {@code from} to {@code until}: none where it passes outside the
     * block shrunk by {@link #IN_BLOCK} (closed, as the shader's comparisons were), else lying in it, and behind a face
     * before each side whose plane its part inside lies less than {@link #BEHIND} from.
     */
    static int kinds(double[] ends, double from, double until, int[] block) {
        double[] share = {from, until};
        double[] least = new double[AXES];
        double[] most = new double[AXES];
        for (int axis = 0; axis < AXES; axis++) {
            least[axis] = block[axis] + IN_BLOCK;
            most[axis] = block[axis] + 1 - IN_BLOCK;
        }
        if (!clip(ends, share, least, most)) {
            return 0;
        }
        int kinds = 1;
        for (int axis = 0; axis < AXES; axis++) {
            double one = ends[axis] + (ends[axis + AXES] - ends[axis]) * share[0] - block[axis];
            double other = ends[axis] + (ends[axis + AXES] - ends[axis]) * share[1] - block[axis];
            kinds |= Math.max(one, other) < BEHIND ? 1 << (LOW_SIDE[axis] + 1) : 0;
            kinds |= 1 - Math.min(one, other) < BEHIND ? 1 << (LOW_SIDE[axis] + 2) : 0;
        }
        return kinds;
    }

    /**
     * Narrows a share of a stretch, {@code share[0]} to {@code share[1]}, to where it lies within a box from its least
     * corner to its most, its faces counted in, slab by slab; whether any is left, none leaving it ending before it
     * starts.
     */
    private static boolean clip(double[] ends, double[] share, double[] least, double[] most) {
        for (int axis = 0; axis < AXES; axis++) {
            double along = ends[axis + AXES] - ends[axis];
            double low = least[axis] - ends[axis];
            double high = most[axis] - ends[axis];
            share[1] = along == 0 && (low > 0 || high < 0) ? -1 : share[1];
            if (along != 0) {
                share[0] = Math.max(share[0], Math.min(low / along, high / along));
                share[1] = Math.min(share[1], Math.max(low / along, high / along));
            }
        }
        return share[0] <= share[1];
    }

    private static double square(double value) {
        return value * value;
    }
}

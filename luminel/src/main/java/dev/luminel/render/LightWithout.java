package dev.luminel.render;

import dev.luminel.lights.BlockCells;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Arrays;
import java.util.function.LongSupplier;

/**
 * The game's block light as it would be without some of the blocks that give it off, worked out over a copy as the
 * game's own light engine works it out when a lamp is broken, the world's light left as it is: for the lights that
 * stand in for their blocks' game light, which our renderer then takes out of the picture where those lights fall.
 * The game's block light at a block is the most any source gives it, a level less for each block on the way, so a
 * source's share cannot be subtracted. Instead the light the left-out blocks give is flooded from them by the engine's
 * rule; a block the engine holds brighter than that is lit by something else and keeps its level; the rest are cleared
 * and lit again from the kept blocks round them and from the other sources among them. A torch beside a left-out lamp
 * so keeps every level the torch gives.
 *
 * <p>One of these works the light out for one cluster of left-out blocks at a time, those near enough for their light
 * to meet, in arrays over the box their light can reach, kept for the next cluster and grown only for a larger box,
 * and in steps, clearing the arrays among them: {@link #work} goes on from where it stopped until its time is up, so
 * that a long run of lamps is spread over frames rather than holding one up.
 */
public final class LightWithout {
    /** The game's brightest block light. */
    public static final int BRIGHTEST = 15;
    /** How far past the left-out blocks the box reaches each way: as far as their light, and the blocks round it. */
    static final int REACH = BRIGHTEST;
    /** The six ways to a block's neighbours, each beside its opposite: down, up, north, south, west, east. */
    private static final int[][] WAYS = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
    /** How many steps are worked between looks at the clock. */
    private static final int STEPS_A_LOOK = 64;
    /** How many places of the arrays a step clears. */
    private static final int CLEARED_A_STEP = 1024;
    /** A block's traits as {@link Blocks#traits} packs them: its dimming, what it gives off, whether it has a shape. */
    private static final int LEVEL_MASK = 0xF;
    private static final int EMISSION_SHIFT = 4;
    private static final int SHAPED = 0x100;
    /** In {@link #without}, a block not cleared, which keeps the light the engine holds. */
    private static final byte KEPT = -1;

    /** The level's blocks and block light as the game's light engine sees them. */
    public interface Blocks {
        /** The block light the engine holds at a block, 0 to 15. */
        int stored(int x, int y, int z);

        /** A block's traits, as {@link LightWithout#traits} packs them, read once a block. */
        int traits(int x, int y, int z);

        /**
         * Whether light passes from a block to its neighbour one of the six ways (0 down, 1 up, 2 north, 3 south, 4
         * west, 5 east), by the faces the two turn to each other; asked only where one of the two has a shape.
         */
        boolean passes(int x, int y, int z, int way);
    }

    /** What is being worked on, each in turn. */
    private enum Stage { CLEAR, SEED, FLOOD, SORT, RELIGHT, SPREAD, LOWER, DONE }

    private Blocks blocks;
    private long[] sources = BlockCells.NONE;
    /** The box's least corner in level blocks and its size. */
    private int leastX;
    private int leastY;
    private int leastZ;
    private int sizeX;
    private int sizeY;
    private int sizeZ;
    /**
     * By a block's place in the box, the first {@code sizeX * sizeY * sizeZ} of each: its traits once read (0 before),
     * and the light the left-out blocks give it.
     */
    private short[] traits = new short[0];
    private byte[] fromSources = new byte[0];
    /** By place: the light the engine holds, for the blocks cleared, and their light without the left-out blocks. */
    private byte[] stored = new byte[0];
    private byte[] without = new byte[0];
    private boolean[] leftOut = new boolean[0];
    /** The places waiting to spread their light, by level, and how far the flood has come through them. */
    private final IntArrayList[] waiting = new IntArrayList[BRIGHTEST + 1];
    private int level = BRIGHTEST;
    private int cursor;
    /** The places the left-out blocks' light reached, and those of them cleared. */
    private final IntArrayList reached = new IntArrayList();
    private final IntArrayList cleared = new IntArrayList();
    /** Once done, the blocks dimmer without the left-out blocks, and the sections holding any. */
    private Long2ByteOpenHashMap lowered = new Long2ByteOpenHashMap();
    private LongOpenHashSet loweredSections = new LongOpenHashSet();
    private Stage stage = Stage.DONE;
    private int steps;

    /** One to work clusters out with, one after another. */
    public LightWithout() {
        for (int at = 0; at <= BRIGHTEST; at++) {
            waiting[at] = new IntArrayList();
        }
    }

    /**
     * Sets out to work the light out without the blocks given, each as {@link BlockCells} packs it, in place of what
     * was worked on before; nothing is read or cleared until {@link #work}.
     */
    public void start(Blocks from, long[] leftOutBlocks) {
        blocks = from;
        sources = leftOutBlocks;
        int[] least = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] most = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (long source : sources) {
            int[] at = {BlockCells.x(source), BlockCells.y(source), BlockCells.z(source)};
            for (int axis = 0; axis < 3; axis++) {
                least[axis] = Math.min(least[axis], at[axis] - REACH);
                most[axis] = Math.max(most[axis], at[axis] + REACH);
            }
        }
        boolean none = sources.length == 0;
        leastX = none ? 0 : least[0];
        leastY = none ? 0 : least[1];
        leastZ = none ? 0 : least[2];
        sizeX = none ? 0 : most[0] - least[0] + 1;
        sizeY = none ? 0 : most[1] - least[1] + 1;
        sizeZ = none ? 0 : most[2] - least[2] + 1;
        level = BRIGHTEST;
        cursor = 0;
        for (IntArrayList places : waiting) {
            places.clear();
        }
        reached.clear();
        cleared.clear();
        lowered = new Long2ByteOpenHashMap();
        loweredSections = new LongOpenHashSet();
        stage = Stage.CLEAR;
    }

    /**
     * A block's traits packed for {@link Blocks#traits}: how many levels light loses entering it (1 for air, more for
     * water, 15 for a block that stops it), what it gives off, 0 to 15, and whether it has a shape the engine asks
     * when light passes its faces.
     */
    public static int traits(int dims, int emission, boolean shaped) {
        return Math.clamp(dims, 1, BRIGHTEST) | emission << EMISSION_SHIFT | (shaped ? SHAPED : 0);
    }

    /** Whether a block with those traits gives off light. */
    public static boolean gives(int traits) {
        return (traits >> EMISSION_SHIFT & LEVEL_MASK) > 0;
    }

    /** The block light without the blocks given, worked out at once: see {@link #lowered()}. */
    public static Long2ByteMap lowered(Blocks blocks, long[] sources) {
        LightWithout light = new LightWithout();
        light.start(blocks, sources);
        light.work(() -> 0L, 1L);
        return light.lowered();
    }

    /**
     * Works on from where it stopped until it is done or {@code clock}, in nanoseconds, reaches {@code deadline};
     * whether it is done.
     */
    public boolean work(LongSupplier clock, long deadline) {
        while (stage != Stage.DONE && (++steps % STEPS_A_LOOK != 0 || clock.getAsLong() < deadline)) {
            step();
        }
        return stage == Stage.DONE;
    }

    /** How many blocks the left-out blocks' light reached, for the report. */
    public int reached() {
        return reached.size();
    }

    /**
     * Once done, the blocks dimmer without the left-out blocks than the engine holds them, each as {@link BlockCells}
     * packs it, with their light then; a map of its own, which the next work leaves as it is.
     */
    public Long2ByteMap lowered() {
        return lowered;
    }

    /** Once done, the sections holding a block of {@link #lowered()}, each as {@link BlockCells} packs it. */
    public LongOpenHashSet loweredSections() {
        return loweredSections;
    }

    /** One step of the stage in hand, or on to the next stage. */
    private void step() {
        switch (stage) {
            case CLEAR -> clearNext();
            case SEED -> seed();
            case FLOOD -> spreadNext(fromSources, Stage.SORT);
            case SORT -> sortNext();
            case RELIGHT -> relightNext();
            case SPREAD -> spreadNext(without, Stage.LOWER);
            case LOWER -> lowerNext();
            default -> { }
        }
    }

    /** Clears the next run of the box's places, growing the arrays first for a box larger than they hold. */
    private void clearNext() {
        int size = sizeX * sizeY * sizeZ;
        if (traits.length < size) {
            traits = new short[size];
            fromSources = new byte[size];
            stored = new byte[size];
            without = new byte[size];
            leftOut = new boolean[size];
        }
        int end = Math.min(cursor + CLEARED_A_STEP, size);
        Arrays.fill(traits, cursor, end, (short) 0);
        Arrays.fill(fromSources, cursor, end, (byte) 0);
        Arrays.fill(stored, cursor, end, (byte) 0);
        Arrays.fill(without, cursor, end, KEPT);
        Arrays.fill(leftOut, cursor, end, false);
        cursor = end;
        if (cursor >= size) {
            cursor = 0;
            stage = Stage.SEED;
        }
    }

    /** Marks the left-out blocks and the light each gives, to flood from. */
    private void seed() {
        for (long source : sources) {
            int place = place(BlockCells.x(source), BlockCells.y(source), BlockCells.z(source));
            leftOut[place] = true;
            raise(fromSources, place, traitsAt(place) >> EMISSION_SHIFT & LEVEL_MASK);
        }
        stage = Stage.FLOOD;
    }

    /** Notes the next cleared place if it came out dimmer without the left-out blocks, with its section. */
    private void lowerNext() {
        if (cursor >= cleared.size()) {
            cursor = 0;
            stage = Stage.DONE;
            return;
        }
        int place = cleared.getInt(cursor++);
        if (without[place] < stored[place]) {
            int x = x(place);
            int y = y(place);
            int z = z(place);
            lowered.put(BlockCells.of(x, y, z), without[place]);
            loweredSections.add(BlockCells.of(x >> 4, y >> 4, z >> 4));
        }
    }

    /** Spreads the next waiting place's light to its neighbours, brightest first; all spread, goes on to a stage. */
    private void spreadNext(byte[] light, Stage then) {
        while (level > 1 && cursor >= waiting[level].size()) {
            waiting[level].clear();
            level--;
            cursor = 0;
        }
        if (level <= 1) {
            waiting[1].clear();
            level = BRIGHTEST;
            cursor = 0;
            stage = then;
            return;
        }
        int place = waiting[level].getInt(cursor++);
        if (light[place] != level) {
            return;
        }
        for (int way = 0; way < WAYS.length; way++) {
            int beside = beside(place, way);
            if (beside >= 0 && (light == fromSources || without[beside] != KEPT) && passes(place, beside, way)) {
                raise(light, beside, level - (traitsAt(beside) & LEVEL_MASK));
            }
        }
    }

    /**
     * Sorts the next place the left-out blocks' light reached: one the engine holds no brighter than that light is
     * cleared, to be lit again without them; a brighter one is lit by something else and keeps its light.
     */
    private void sortNext() {
        if (cursor >= reached.size()) {
            cursor = 0;
            stage = Stage.RELIGHT;
            return;
        }
        int place = reached.getInt(cursor++);
        int held = blocks.stored(x(place), y(place), z(place));
        if (fromSources[place] > 0 && held <= fromSources[place]) {
            stored[place] = (byte) held;
            without[place] = 0;
            cleared.add(place);
        }
    }

    /**
     * Lights the next cleared place again by what it gives off itself, unless it is left out, and by its neighbours
     * that kept their light.
     */
    private void relightNext() {
        if (cursor >= cleared.size()) {
            cursor = 0;
            stage = Stage.SPREAD;
            return;
        }
        int place = cleared.getInt(cursor++);
        int own = traitsAt(place);
        if (!leftOut[place]) {
            raise(without, place, own >> EMISSION_SHIFT & LEVEL_MASK);
        }
        for (int way = 0; way < WAYS.length; way++) {
            int beside = beside(place, way);
            if (beside >= 0 && without[beside] == KEPT && passes(beside, place, way ^ 1)) {
                raise(without, place, blocks.stored(x(beside), y(beside), z(beside)) - (own & LEVEL_MASK));
            }
        }
    }

    /** Raises a place to a level, if that is brighter than it has, to spread from there. */
    private void raise(byte[] light, int place, int to) {
        if (to > light[place]) {
            if (light == fromSources && light[place] == 0) {
                reached.add(place);
            }
            light[place] = (byte) to;
            waiting[to].add(place);
        }
    }

    /** Whether light passes from a place to the neighbour that way: always, unless one of the two has a shape. */
    private boolean passes(int from, int to, int way) {
        return ((traitsAt(from) | traitsAt(to)) & SHAPED) == 0 || blocks.passes(x(from), y(from), z(from), way);
    }

    /** A place's traits, read from the level the first time. */
    private int traitsAt(int place) {
        if (traits[place] == 0) {
            traits[place] = (short) blocks.traits(x(place), y(place), z(place));
        }
        return traits[place];
    }

    /** The place of a block of the level in the box. */
    private int place(int x, int y, int z) {
        return ((y - leastY) * sizeZ + z - leastZ) * sizeX + x - leastX;
    }

    /** The place beside a place one of the six ways, or -1 past the box's edge. */
    private int beside(int place, int way) {
        int x = place % sizeX + WAYS[way][0];
        int z = place / sizeX % sizeZ + WAYS[way][2];
        int y = place / (sizeX * sizeZ) + WAYS[way][1];
        boolean inside = x >= 0 && x < sizeX && y >= 0 && y < sizeY && z >= 0 && z < sizeZ;
        return inside ? (y * sizeZ + z) * sizeX + x : -1;
    }

    private int x(int place) {
        return leastX + place % sizeX;
    }

    private int y(int place) {
        return leastY + place / (sizeX * sizeZ);
    }

    private int z(int place) {
        return leastZ + place / sizeX % sizeZ;
    }
}

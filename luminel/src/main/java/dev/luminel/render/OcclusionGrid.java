package dev.luminel.render;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.function.IntConsumer;
import java.util.function.LongSupplier;
import java.util.stream.IntStream;

/**
 * The blocks round the camera that stop light, one bit a block, which a renderer hands its light shader to march rays
 * through: a window of 8 by 8 by 8 sections, 128 blocks a side, from four sections before the camera's to three after
 * it on each axis, so the camera is never nearer than 48 blocks to its edge. Each section's 4096 bits fill a slot of
 * 512 bytes, and the slots fill one buffer of 256 KB, laid out alike on every version so that every shader reads it
 * the same way: a section's slot is {@code ((sy & 7) * 8 + (sz & 7)) * 8 + (sx & 7)} by its section coordinates, and a
 * block's bit within it {@code ((y & 15) * 16 + (z & 15)) * 16 + (x & 15)}, the lowest bit of each byte first.
 *
 * <p>The slots are reused round the window like a torus: as the camera passes into another section the window moves
 * with it, and only the sections coming in take the slots of those going out, cleared until they are read. Sections
 * are read from the level nearest the camera first, within a time budget each frame; one not read yet counts as
 * clear, so light passes it for the frames until it is. A block changing flips its bit, a chunk arriving has its
 * sections read again and one going clears them, and once every section is read one more is read again each frame, in
 * turn, as a safety net for any change the grid was not told of. The slots that changed are handed to the renderer to
 * upload once a frame, in runs.
 *
 * <p>Beside the blocks it keeps a coarse level, one bit for each brick of 4 by 4 by 4 blocks that holds any block that
 * stops light, so that a ray can leap a brick of air whole: 64 bricks a section in 8 bytes at the section's slot
 * number, a brick's bit {@code (((y & 15) >> 2) * 4 + ((z & 15) >> 2)) * 4 + ((x & 15) >> 2)}, 4 KB in all.
 */
public final class OcclusionGrid {
    /** The window's edge, in sections. */
    public static final int SECTIONS = 8;
    /** How many sections of the window lie before the camera's own on each axis; the rest, less one, after it. */
    public static final int SECTIONS_BEFORE = 4;
    /** A section's edge, in blocks. */
    public static final int SECTION_BLOCKS = 16;
    /** The bits of a section, one a block. */
    public static final int SECTION_BITS = SECTION_BLOCKS * SECTION_BLOCKS * SECTION_BLOCKS;
    /** A section's slot, in bytes. */
    public static final int SLOT_BYTES = SECTION_BITS / Byte.SIZE;
    /** The slots of the window, one a section. */
    public static final int SLOTS = SECTIONS * SECTIONS * SECTIONS;
    /** The whole window, in bytes: 256 KB, 65,536 texels of four bytes, the most every GPU takes in a texel buffer. */
    public static final int BYTES = SLOTS * SLOT_BYTES;
    /** A section's bits as longs, which the level's reader fills. */
    public static final int SECTION_LONGS = SECTION_BITS / Long.SIZE;
    /** A brick's edge, in blocks: the coarse level's unit. */
    public static final int BRICK_BLOCKS = 4;
    /** A section's bricks, one bit each, in bytes: 64 bricks. */
    public static final int BRICK_SLOT_BYTES = Long.BYTES;
    /** The coarse level, in bytes: a section's bricks in each slot. */
    public static final int BRICK_BYTES = SLOTS * BRICK_SLOT_BYTES;
    /** The bricks along a section's edge. */
    private static final int BRICKS_ACROSS = SECTION_BLOCKS / BRICK_BLOCKS;
    /** The longs of a section's bits holding one layer of its blocks in y, each four rows in z, a brick deep. */
    private static final int LAYER_LONGS = SECTION_BLOCKS * SECTION_BLOCKS / Long.SIZE;
    /**
     * One brick's blocks in a long of a section's bits, which holds four rows of 16 blocks along x, one brick deep in z
     * and one layer in y: the four blocks of each row the brick of least x holds.
     */
    private static final long BRICK_ROWS = 0x000F_000F_000F_000FL;
    /** How far a section's coordinate is shifted from a block's: 16 blocks a section. */
    private static final int SECTION_SHIFT = 4;
    /** The window's offsets from its least corner, as slot-ordered numbers, nearest the camera's section first. */
    private static final int[] NEAREST_FIRST = IntStream.range(0, SLOTS).boxed()
        .sorted(Comparator.comparingInt(OcclusionGrid::distanceFromCamera)).mapToInt(Integer::intValue).toArray();

    /** The slots' bits, as the renderer uploads them. */
    private final ByteBuffer bytes = ByteBuffer.allocateDirect(BYTES).order(ByteOrder.LITTLE_ENDIAN);
    /** The bricks' bits, a long a slot, as the renderer uploads them. */
    private final ByteBuffer bricks = ByteBuffer.allocateDirect(BRICK_BYTES).order(ByteOrder.LITTLE_ENDIAN);
    /** Whether each slot holds its section as read, or waits to be read. */
    private final boolean[] read = new boolean[SLOTS];
    /** The slots changed since the renderer last uploaded them. */
    private final BitSet changed = new BitSet(SLOTS);
    /** A section's bits as the level's reader gives them, before they go into its slot. */
    private final long[] reading = new long[SECTION_LONGS];
    /** The window's least corner, in sections, once it follows a camera. */
    private int leastX;
    private int leastY;
    private int leastZ;
    private boolean placed;
    /** How many slots wait to be read: all of them until the grid follows a camera and reads them. */
    private int waiting = SLOTS;
    /** Where the safety net reads next, among the window's offsets nearest first. */
    private int checked;

    /**
     * Reads a section of the level for the grid: which of its blocks stop light, each as the bit the grid lays out,
     * {@code bits[i >> 6]}'s bit {@code i & 63} for the block numbered i in its section. {@code bits} come cleared, and
     * a section whose chunk is not loaded, or which lies above or below the level, leaves them so.
     */
    public interface Sections {
        void read(int sectionX, int sectionY, int sectionZ, long[] bits);
    }

    /** Takes a run of the grid's bytes that changed, to upload them where they lie in the renderer's buffer. */
    public interface Upload {
        /** {@code changed} holds the bytes from {@code offset} on, from its position to its limit. */
        void bytes(int offset, ByteBuffer changed);
    }

    /** A fresh grid, every slot clear and changed, so that the renderer's first upload clears whatever it held. */
    public OcclusionGrid() {
        changed.set(0, SLOTS);
    }

    /** The slot of a section, by its section coordinates, as every shader finds it. */
    public static int slot(int sectionX, int sectionY, int sectionZ) {
        return ((sectionY & (SECTIONS - 1)) * SECTIONS + (sectionZ & (SECTIONS - 1))) * SECTIONS
            + (sectionX & (SECTIONS - 1));
    }

    /** The bit of the brick holding a block within its section's brick slot, by the block's coordinates. */
    public static int brick(int x, int y, int z) {
        int across = (x & (SECTION_BLOCKS - 1)) / BRICK_BLOCKS;
        int row = (z & (SECTION_BLOCKS - 1)) / BRICK_BLOCKS;
        int layer = (y & (SECTION_BLOCKS - 1)) / BRICK_BLOCKS;
        return (layer * BRICKS_ACROSS + row) * BRICKS_ACROSS + across;
    }

    /** A block's bit within its section's slot, by its block coordinates. */
    public static int bit(int x, int y, int z) {
        return ((y & (SECTION_BLOCKS - 1)) * SECTION_BLOCKS + (z & (SECTION_BLOCKS - 1))) * SECTION_BLOCKS
            + (x & (SECTION_BLOCKS - 1));
    }

    /**
     * Moves the window to keep the camera at that place, in world blocks, in its section four from the window's least
     * corner: the sections coming in take the slots of those going out, cleared until they are read.
     */
    public void follow(double x, double y, double z) {
        int newX = sectionOf(x) - SECTIONS_BEFORE;
        int newY = sectionOf(y) - SECTIONS_BEFORE;
        int newZ = sectionOf(z) - SECTIONS_BEFORE;
        if (placed && newX == leastX && newY == leastY && newZ == leastZ) {
            return;
        }
        boolean wasPlaced = placed;
        int oldX = leastX;
        int oldY = leastY;
        int oldZ = leastZ;
        leastX = newX;
        leastY = newY;
        leastZ = newZ;
        placed = true;
        for (int offset = 0; offset < SLOTS; offset++) {
            int sectionX = newX + offset % SECTIONS;
            int sectionY = newY + offset / (SECTIONS * SECTIONS);
            int sectionZ = newZ + offset / SECTIONS % SECTIONS;
            if (!wasPlaced || !within(sectionX - oldX, sectionY - oldY, sectionZ - oldZ)) {
                clear(slot(sectionX, sectionY, sectionZ), false);
            }
        }
    }

    /** Whether the window holds that section, by its section coordinates. */
    public boolean holds(int sectionX, int sectionY, int sectionZ) {
        return placed && within(sectionX - leastX, sectionY - leastY, sectionZ - leastZ);
    }

    /**
     * Notes that a block now stops light or not, by its block coordinates, flipping its bit and its brick's; a block
     * outside the window, or in a section not read yet, waits for its section to be read.
     */
    public void set(int x, int y, int z, boolean stopsLight) {
        int sectionX = x >> SECTION_SHIFT;
        int sectionY = y >> SECTION_SHIFT;
        int sectionZ = z >> SECTION_SHIFT;
        if (!holds(sectionX, sectionY, sectionZ)) {
            return;
        }
        int slot = slot(sectionX, sectionY, sectionZ);
        if (!read[slot]) {
            return;
        }
        int bit = bit(x, y, z);
        int at = slot * SLOT_BYTES + (bit >> 3);
        int mask = 1 << (bit & 7);
        byte before = bytes.get(at);
        byte after = (byte) (stopsLight ? before | mask : before & ~mask);
        if (after != before) {
            bytes.put(at, after);
            changed.set(slot);
            setBrick(slot, x, y, z, stopsLight || brickHolds(slot, x, y, z));
        }
    }

    /** Whether the brick holding a block holds any block that stops light, as the grid holds it now. */
    public boolean brickStopsLight(int x, int y, int z) {
        int sectionX = x >> SECTION_SHIFT;
        int sectionY = y >> SECTION_SHIFT;
        int sectionZ = z >> SECTION_SHIFT;
        if (!holds(sectionX, sectionY, sectionZ)) {
            return false;
        }
        long bits = bricks.getLong(slot(sectionX, sectionY, sectionZ) * BRICK_SLOT_BYTES);
        return (bits & 1L << brick(x, y, z)) != 0;
    }

    /** Whether a block stops light as the grid holds it now: false outside the window and in sections not read yet. */
    public boolean stopsLight(int x, int y, int z) {
        int sectionX = x >> SECTION_SHIFT;
        int sectionY = y >> SECTION_SHIFT;
        int sectionZ = z >> SECTION_SHIFT;
        if (!holds(sectionX, sectionY, sectionZ)) {
            return false;
        }
        int bit = bit(x, y, z);
        return (bytes.get(slot(sectionX, sectionY, sectionZ) * SLOT_BYTES + (bit >> 3)) & 1 << (bit & 7)) != 0;
    }

    /** Has a chunk's sections in the window read again, as the chunk arrives with blocks the grid has not read. */
    public void chunkArrived(int chunkX, int chunkZ) {
        forColumn(chunkX, chunkZ, this::readAgain);
    }

    /** Clears a chunk's sections in the window, as the chunk goes; they are read again if it comes back. */
    public void chunkLeft(int chunkX, int chunkZ) {
        forColumn(chunkX, chunkZ, slot -> clear(slot, true));
    }

    /**
     * Reads sections from the level, nearest the camera first, while {@code clock} (in nanoseconds) says the budget
     * is not spent, at least one when any waits; once none waits, reads one again, in turn, as a safety net.
     */
    public void update(Sections sections, long budgetNanos, LongSupplier clock) {
        if (!placed) {
            return;
        }
        if (waiting == 0) {
            checked = (checked + 1) % SLOTS;
            readSection(sections, NEAREST_FIRST[checked]);
            return;
        }
        long deadline = clock.getAsLong() + budgetNanos;
        for (int at = nextWaiting(0); at < SLOTS; at = nextWaiting(at + 1)) {
            readSection(sections, NEAREST_FIRST[at]);
            if (clock.getAsLong() >= deadline) {
                return;
            }
        }
    }

    /** The first offset waiting to be read, among the window's offsets nearest first from {@code from} on. */
    private int nextWaiting(int from) {
        int at = from;
        while (at < SLOTS && read[slotOfOffset(NEAREST_FIRST[at])]) {
            at++;
        }
        return at;
    }

    /** How many of the window's sections hold their blocks as read, of {@link #SLOTS}. */
    public int sectionsRead() {
        return SLOTS - waiting;
    }

    /**
     * Hands every run of slots changed since the last upload over, its blocks to {@code blocks} and its bricks to
     * {@code coarse}, then counts them uploaded.
     */
    public void upload(Upload blocks, Upload coarse) {
        for (int first = changed.nextSetBit(0); first >= 0; first = changed.nextSetBit(first)) {
            int end = changed.nextClearBit(first);
            blocks.bytes(first * SLOT_BYTES, bytes.slice(first * SLOT_BYTES, (end - first) * SLOT_BYTES));
            coarse.bytes(first * BRICK_SLOT_BYTES,
                bricks.slice(first * BRICK_SLOT_BYTES, (end - first) * BRICK_SLOT_BYTES));
            first = end;
        }
        changed.clear();
    }

    /** Reads the section at that offset in the window into its slot, marking the slot changed if its bits did. */
    private void readSection(Sections sections, int offset) {
        int sectionX = leastX + offset % SECTIONS;
        int sectionY = leastY + offset / (SECTIONS * SECTIONS);
        int sectionZ = leastZ + offset / SECTIONS % SECTIONS;
        int slot = slot(sectionX, sectionY, sectionZ);
        Arrays.fill(reading, 0L);
        sections.read(sectionX, sectionY, sectionZ, reading);
        int base = slot * SLOT_BYTES;
        for (int word = 0; word < SECTION_LONGS; word++) {
            int at = base + word * Long.BYTES;
            if (bytes.getLong(at) != reading[word]) {
                bytes.putLong(at, reading[word]);
                changed.set(slot);
            }
        }
        bricks.putLong(slot * BRICK_SLOT_BYTES, brickBits(reading));
        markRead(slot, true);
    }

    /** A section's brick bits, from its blocks' bits as longs. */
    private static long brickBits(long[] blocks) {
        long bits = 0L;
        for (int word = 0; word < SECTION_LONGS; word++) {
            bits |= bricksOf(blocks[word], word);
        }
        return bits;
    }

    /**
     * The brick bits of the bricks a long of a section's blocks touches: the long numbered {@code index} holds the
     * blocks of one layer in y and four rows in z, so it lies in one row of four bricks along x.
     */
    private static long bricksOf(long word, int index) {
        int layer = index / LAYER_LONGS / BRICK_BLOCKS;
        int row = index % LAYER_LONGS;
        int first = (layer * BRICKS_ACROSS + row) * BRICKS_ACROSS;
        long bits = 0L;
        for (int across = 0; across < BRICKS_ACROSS; across++) {
            if ((word & BRICK_ROWS << across * BRICK_BLOCKS) != 0) {
                bits |= 1L << first + across;
            }
        }
        return bits;
    }

    /** Whether the brick holding a block, in that slot, holds any block that stops light, by the slot's blocks. */
    private boolean brickHolds(int slot, int x, int y, int z) {
        long rows = BRICK_ROWS << (x & (SECTION_BLOCKS - 1)) / BRICK_BLOCKS * BRICK_BLOCKS;
        int lowest = y & (SECTION_BLOCKS - 1) & -BRICK_BLOCKS;
        int row = (z & (SECTION_BLOCKS - 1)) / BRICK_BLOCKS;
        for (int layer = lowest; layer < lowest + BRICK_BLOCKS; layer++) {
            long word = bytes.getLong(slot * SLOT_BYTES + (layer * LAYER_LONGS + row) * Long.BYTES);
            if ((word & rows) != 0) {
                return true;
            }
        }
        return false;
    }

    /** Sets or clears the bit of the brick holding a block, in that slot. */
    private void setBrick(int slot, int x, int y, int z, boolean holds) {
        int at = slot * BRICK_SLOT_BYTES;
        long bit = 1L << brick(x, y, z);
        long before = bricks.getLong(at);
        bricks.putLong(at, holds ? before | bit : before & ~bit);
    }

    /** Clears a slot, counted read (nothing there to read) or waiting to be read. */
    private void clear(int slot, boolean countRead) {
        int base = slot * SLOT_BYTES;
        for (int word = 0; word < SECTION_LONGS; word++) {
            bytes.putLong(base + word * Long.BYTES, 0L);
        }
        bricks.putLong(slot * BRICK_SLOT_BYTES, 0L);
        changed.set(slot);
        markRead(slot, countRead);
    }

    /** Has a slot wait to be read again, keeping its bits until it is. */
    private void readAgain(int slot) {
        markRead(slot, false);
    }

    private void markRead(int slot, boolean isRead) {
        if (read[slot] != isRead) {
            read[slot] = isRead;
            waiting += isRead ? -1 : 1;
        }
    }

    /** Does something to the slot of each of a chunk's sections in the window. */
    private void forColumn(int chunkX, int chunkZ, IntConsumer action) {
        if (!placed || chunkX - leastX < 0 || chunkX - leastX >= SECTIONS || chunkZ - leastZ < 0
            || chunkZ - leastZ >= SECTIONS) {
            return;
        }
        for (int sectionY = leastY; sectionY < leastY + SECTIONS; sectionY++) {
            action.accept(slot(chunkX, sectionY, chunkZ));
        }
    }

    /** The slot of the section at that offset in the window. */
    private int slotOfOffset(int offset) {
        return slot(leastX + offset % SECTIONS, leastY + offset / (SECTIONS * SECTIONS),
            leastZ + offset / SECTIONS % SECTIONS);
    }

    /** Whether an offset from the window's least corner, in sections, lies within it. */
    private static boolean within(int offsetX, int offsetY, int offsetZ) {
        return offsetX >= 0 && offsetX < SECTIONS && offsetY >= 0 && offsetY < SECTIONS && offsetZ >= 0
            && offsetZ < SECTIONS;
    }

    /** The section a world coordinate falls in. */
    private static int sectionOf(double coordinate) {
        return (int) Math.floor(coordinate) >> SECTION_SHIFT;
    }

    /** How far an offset in the window, numbered as its slot is, lies from the camera's section, squared. */
    private static int distanceFromCamera(int offset) {
        int x = offset % SECTIONS - SECTIONS_BEFORE;
        int y = offset / (SECTIONS * SECTIONS) - SECTIONS_BEFORE;
        int z = offset / SECTIONS % SECTIONS - SECTIONS_BEFORE;
        return x * x + y * y + z * z;
    }
}

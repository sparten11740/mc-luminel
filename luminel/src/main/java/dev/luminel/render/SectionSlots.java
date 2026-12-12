package dev.luminel.render;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.LongSupplier;

/**
 * Sections of the level a grid keeps, in the window round the camera ({@link SectionWindow}) or a ship's box
 * ({@link ShipGrid}), each in a slot of the same number of bytes in one buffer where its {@link Layout} puts it (none
 * for {@link BlockLightSections}, which keeps its own). Each slot holds its section as read or waits to be read, and
 * notes when its bytes last changed by a count of changes.
 */
abstract class SectionSlots {
    /** How far a section's coordinate is shifted from a block's: 16 blocks a section. */
    static final int SECTION_SHIFT = 4;
    /** A section's edge, in blocks. */
    static final int SECTION_BLOCKS = 1 << SECTION_SHIFT;
    /** A section's edge less one: a block's coordinates within its section are its coordinates' low bits. */
    static final int IN_SECTION = SECTION_BLOCKS - 1;
    /** How far a block's number within its section is shifted to give its z and its y: 16 blocks a row, 256 a layer. */
    static final int Z_SHIFT = SECTION_SHIFT;
    static final int Y_SHIFT = 2 * SECTION_SHIFT;
    /** The blocks of a section. */
    static final int SECTION_VOLUME = SECTION_BLOCKS * SECTION_BLOCKS * SECTION_BLOCKS;

    /** Enough zeros to clear any recycled slot, including a full byte per block for the light grids. */
    private static final byte[] BLANK = new byte[SECTION_VOLUME];

    /** Where a grid's sections lie in its slots, and the order it reads them in. */
    interface Layout {
        /** The slot holding the section at those section coordinates, or -1 when the grid holds no such section. */
        int slotOf(int sectionX, int sectionY, int sectionZ);

        /** How many sections the grid reads in turn: every one it holds, none while it holds none. */
        int sectionsInOrder();

        /** The section the grid reads {@code n}-th, its section coordinates into {@code into}. */
        void sectionInOrder(int n, int[] into);
    }

    /** Reads a section of the level into its slot, by its section coordinates. */
    interface Reader {
        void read(int sectionX, int sectionY, int sectionZ);
    }

    /** The slots' bytes. */
    final ByteBuffer bytes;
    /** A section's bytes as read from the level, before {@link #store} puts them into its slot. */
    final byte[] reading;
    private final ByteBuffer readingBytes;
    private final Layout layout;
    private final int slotBytes;
    /** Whether each slot holds its section as read, or waits to be read. */
    private final boolean[] read;
    /** When each slot last changed, by {@link #changes}: 0 for one unchanged since the grid was made. */
    private final long[] changedAt;
    /** How many times any slot has changed since the grid was made. */
    private long changes;
    /** How many slots wait to be read. */
    private int waiting;
    /** Where the safety net reads next, in the layout's order. */
    private int checked;
    private final int[] section = new int[3];

    /** Slots for that many sections of {@code slotBytes} each, every one waiting to be read; direct to be uploaded. */
    SectionSlots(Layout layout, int slots, int slotBytes, boolean direct) {
        this.layout = layout;
        this.slotBytes = slotBytes;
        bytes = (direct ? ByteBuffer.allocateDirect(slots * slotBytes) : ByteBuffer.allocate(slots * slotBytes))
            .order(ByteOrder.LITTLE_ENDIAN);
        reading = new byte[slotBytes];
        readingBytes = ByteBuffer.wrap(reading);
        read = new boolean[slots];
        changedAt = new long[slots];
        waiting = slots;
    }

    /** A block's number within its section, by its block coordinates: x fastest, then z, then y, as the game's. */
    static int inSection(int x, int y, int z) {
        return (y & IN_SECTION) << Y_SHIFT | (z & IN_SECTION) << Z_SHIFT | x & IN_SECTION;
    }

    /** The slot holding the section at those section coordinates, or -1 when the grid holds no such section. */
    final int slotOf(int sectionX, int sectionY, int sectionZ) {
        return layout.slotOf(sectionX, sectionY, sectionZ);
    }

    /** How many times a slot has changed since the grid was made: a mark to ask {@link #changedSince} by later. */
    public final long changes() {
        return changes;
    }

    /** Whether a slot has changed since the grid counted {@code mark} changes. */
    final boolean changedSince(int slot, long mark) {
        return changedAt[slot] > mark;
    }

    /** How many slots wait to be read. */
    final int waiting() {
        return waiting;
    }

    /** Whether a slot holds its section as read. */
    final boolean isRead(int slot) {
        return read[slot];
    }

    /**
     * Reads waiting sections in the layout's order until {@code budgetNanos} by {@code clock} is spent, at least one;
     * once none waits, reads one again, in turn, as a safety net for changes the grid was not told of.
     */
    final void readSections(Reader reader, long budgetNanos, LongSupplier clock) {
        int count = layout.sectionsInOrder();
        if (count == 0) {
            return;
        }
        if (waiting == 0) {
            checked = (checked + 1) % count;
            if (!readSoon(slotInOrder(checked))) {
                readInOrder(reader, checked);
            }
            return;
        }
        long deadline = clock.getAsLong() + budgetNanos;
        for (int n = nextWaiting(0, count); n < count; n = nextWaiting(n + 1, count)) {
            readInOrder(reader, n);
            if (clock.getAsLong() >= deadline) {
                return;
            }
        }
    }

    /** Puts the section just read ({@link #reading}) into its slot, counted read, and changed if its bytes did. */
    final void store(int slot) {
        int base = slot * slotBytes;
        if (!bytes.slice(base, slotBytes).equals(readingBytes)) {
            bytes.put(base, reading, 0, slotBytes);
            markChanged(slot);
        }
        markRead(slot, true);
    }

    /** Clears a slot, counted read (nothing there to read) or waiting to be read. */
    final void clear(int slot, boolean countRead) {
        // A new buffer is already zeroed. Its first clear must still invalidate the old texture contents.
        if (changedAt[slot] != 0) {
            bytes.put(slot * slotBytes, BLANK, 0, slotBytes);
        }
        markChanged(slot);
        markRead(slot, countRead);
        cleared(slot);
    }

    /** Whether a slot is to be read again soon, which the safety net leaves it to; never, unless a grid says so. */
    boolean readSoon(int slot) {
        return false;
    }

    /** Drops what a grid keeps of a slot beside its bytes, as the slot is cleared. */
    void cleared(int slot) {
    }

    /** Has a slot wait to be read again, keeping its bytes until it is. */
    final void readAgain(int slot) {
        markRead(slot, false);
    }

    /** Has every slot wait to be read again, keeping its bytes until it is, as what was read from them may be stale. */
    final void readAllAgain() {
        for (int slot = 0; slot < read.length; slot++) {
            readAgain(slot);
        }
    }

    /** Notes that a slot's bytes changed, for {@link #changedSince}. */
    final void markChanged(int slot) {
        changedAt[slot] = ++changes;
    }

    /** Notes whether a slot holds its section as read. */
    final void markRead(int slot, boolean isRead) {
        if (read[slot] != isRead) {
            read[slot] = isRead;
            waiting += isRead ? -1 : 1;
        }
    }

    /** The first section waiting to be read, in the layout's order from {@code from} on; {@code count} for none. */
    private int nextWaiting(int from, int count) {
        int n = from;
        while (n < count && read[slotInOrder(n)]) {
            n++;
        }
        return n;
    }

    private int slotInOrder(int n) {
        layout.sectionInOrder(n, section);
        return layout.slotOf(section[0], section[1], section[2]);
    }

    private void readInOrder(Reader reader, int n) {
        layout.sectionInOrder(n, section);
        reader.read(section[0], section[1], section[2]);
    }
}

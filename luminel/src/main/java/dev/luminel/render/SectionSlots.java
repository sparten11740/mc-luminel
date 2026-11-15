package dev.luminel.render;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Blocks that stop light, one bit a block, kept a section to a slot of {@link OcclusionGrid#SLOT_BYTES} in one buffer,
 * as the grid round the camera and a ship's grid both keep them: a block's bit within its section's slot is
 * {@link OcclusionGrid#bit}, the lowest bit of each byte first, so a row of 16 blocks along x is two bytes. Which slot
 * holds a section is each grid's own ({@link #slotOf}). Each slot holds its section as read from the level, or waits
 * to be read (keeping its bits until it is), and notes when it last changed by a count of changes.
 */
abstract class SectionSlots implements Occupancy {
    /** How far a section's coordinate is shifted from a block's: 16 blocks a section. */
    static final int SECTION_SHIFT = 4;

    /** The slots' bits. */
    final ByteBuffer bytes;
    /** Whether each slot holds its section as read, or waits to be read. */
    private final boolean[] read;
    /** When each slot last changed, by {@link #changes}: 0 for one unchanged since the grid was made. */
    private final long[] changedAt;
    /** How many times a slot has changed since the grid was made, counting up, so a later change has a higher count. */
    private long changes;
    /** How many slots wait to be read: all of them until they are. */
    private int waiting;
    /** A section's bits as the level's reader gives them, before they go into its slot. */
    private final long[] reading = new long[OcclusionGrid.SECTION_LONGS];

    /** Slots for that many sections, every one waiting to be read. */
    SectionSlots(int slots) {
        bytes = ByteBuffer.allocate(slots * OcclusionGrid.SLOT_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        read = new boolean[slots];
        changedAt = new long[slots];
        waiting = slots;
    }

    /** The slot holding the section at those section coordinates, or -1 when the grid holds no such section. */
    abstract int slotOf(int sectionX, int sectionY, int sectionZ);

    /**
     * Notes that a block now stops light or not, by its block coordinates, flipping its bit; a block in no section
     * held, or in one not read yet, waits for its section to be read.
     */
    public void set(int x, int y, int z, boolean stopsLight) {
        int slot = slotOf(x >> SECTION_SHIFT, y >> SECTION_SHIFT, z >> SECTION_SHIFT);
        if (slot < 0 || !read[slot]) {
            return;
        }
        int bit = OcclusionGrid.bit(x, y, z);
        int at = slot * OcclusionGrid.SLOT_BYTES + (bit >> 3);
        int mask = 1 << (bit & 7);
        byte before = bytes.get(at);
        byte after = (byte) (stopsLight ? before | mask : before & ~mask);
        if (after != before) {
            bytes.put(at, after);
            markChanged(slot);
        }
    }

    /** Whether a block stops light as the grid holds it now: false in sections not held, and in those not read yet. */
    public boolean stopsLight(int x, int y, int z) {
        int slot = slotOf(x >> SECTION_SHIFT, y >> SECTION_SHIFT, z >> SECTION_SHIFT);
        if (slot < 0) {
            return false;
        }
        int bit = OcclusionGrid.bit(x, y, z);
        return (bytes.get(slot * OcclusionGrid.SLOT_BYTES + (bit >> 3)) & 1 << (bit & 7)) != 0;
    }

    @Override
    public int stopsLightRow(int x, int y, int z) {
        int slot = slotOf(x >> SECTION_SHIFT, y >> SECTION_SHIFT, z >> SECTION_SHIFT);
        if (slot < 0) {
            return 0;
        }
        return bytes.getShort(slot * OcclusionGrid.SLOT_BYTES + (OcclusionGrid.bit(0, y, z) >> 3)) & 0xFFFF;
    }

    @Override
    public long changes() {
        return changes;
    }

    /** Whether the section has changed since {@code mark}; a section the grid does not hold never has. */
    @Override
    public boolean changedSince(int sectionX, int sectionY, int sectionZ, long mark) {
        int slot = slotOf(sectionX, sectionY, sectionZ);
        return slot >= 0 && changedSince(slot, mark);
    }

    /** Whether a slot has changed since the grid counted {@code mark} changes. */
    boolean changedSince(int slot, long mark) {
        return changedAt[slot] > mark;
    }

    /** How many slots wait to be read. */
    int waiting() {
        return waiting;
    }

    /** Whether a slot holds its section as read. */
    boolean isRead(int slot) {
        return read[slot];
    }

    /**
     * Reads the section at those section coordinates from the level into its slot, marking the slot changed if its
     * bits did; nothing for a section the grid does not hold.
     */
    void readSection(OcclusionGrid.Sections sections, int sectionX, int sectionY, int sectionZ) {
        int slot = slotOf(sectionX, sectionY, sectionZ);
        if (slot < 0) {
            return;
        }
        Arrays.fill(reading, 0L);
        sections.read(sectionX, sectionY, sectionZ, reading);
        int base = slot * OcclusionGrid.SLOT_BYTES;
        for (int word = 0; word < OcclusionGrid.SECTION_LONGS; word++) {
            int at = base + word * Long.BYTES;
            if (bytes.getLong(at) != reading[word]) {
                bytes.putLong(at, reading[word]);
                markChanged(slot);
            }
        }
        markRead(slot, true);
    }

    /** Clears a slot, counted read (nothing there to read) or waiting to be read. */
    void clear(int slot, boolean countRead) {
        int base = slot * OcclusionGrid.SLOT_BYTES;
        for (int word = 0; word < OcclusionGrid.SECTION_LONGS; word++) {
            bytes.putLong(base + word * Long.BYTES, 0L);
        }
        markChanged(slot);
        markRead(slot, countRead);
    }

    /** Has a slot wait to be read again, keeping its bits until it is. */
    void readAgain(int slot) {
        markRead(slot, false);
    }

    /** Notes that a slot's bits changed, for {@link #changedSince}. */
    private void markChanged(int slot) {
        changedAt[slot] = ++changes;
    }

    private void markRead(int slot, boolean isRead) {
        if (read[slot] != isRead) {
            read[slot] = isRead;
            waiting += isRead ? -1 : 1;
        }
    }
}

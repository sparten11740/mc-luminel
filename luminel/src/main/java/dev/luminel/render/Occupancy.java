package dev.luminel.render;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.LongBuffer;
import java.util.Arrays;

/**
 * Which blocks stop light, one bit a block, as a visibility volume reads them ({@link VisibilityVolume}): the blocks
 * round the camera ({@link OcclusionGrid}), or a ship's blocks in its plot ({@link ShipGrid}). Each section's bits fill
 * a slot of {@link #SLOT_BYTES}, a block's bit its number within its section ({@link #inSection}), the lowest bit of
 * each byte first, so a row of 16 blocks along x is two bytes. A slot waiting to be read again keeps its bits until it
 * is, and its changes are counted, so that a volume can tell whether a block in its box has changed since it was
 * worked out.
 */
abstract class Occupancy extends SectionSlots {
    /** A section's slot, in bytes: a bit a block. */
    static final int SLOT_BYTES = SECTION_VOLUME / Byte.SIZE;
    /** A section's bits as longs, which the level's reader fills. */
    static final int SECTION_LONGS = SECTION_VOLUME / Long.SIZE;

    /** A section's bits as the level's reader gives them, and the bytes read they go into. */
    private final long[] bits = new long[SECTION_LONGS];
    private final LongBuffer readingLongs = ByteBuffer.wrap(reading).order(ByteOrder.LITTLE_ENDIAN).asLongBuffer();

    Occupancy(Layout layout, int slots) {
        super(layout, slots, SLOT_BYTES, false);
    }

    /**
     * Notes that a block now stops light or not, by its block coordinates, flipping its bit; a block in no section
     * held, or in one not read yet, waits for its section to be read.
     */
    public void set(int x, int y, int z, boolean stopsLight) {
        int slot = slotOf(x >> SECTION_SHIFT, y >> SECTION_SHIFT, z >> SECTION_SHIFT);
        if (slot < 0 || !isRead(slot)) {
            return;
        }
        int bit = inSection(x, y, z);
        int at = slot * SLOT_BYTES + (bit >> 3);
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
        int bit = inSection(x, y, z);
        return (bytes.get(slot * SLOT_BYTES + (bit >> 3)) & 1 << (bit & 7)) != 0;
    }

    /**
     * Which of a row of 16 blocks along x stop light, as held now, as the low 16 bits: the row of the section holding
     * the block at those coordinates, its block of least x the lowest bit; none where no section is held.
     */
    final int stopsLightRow(int x, int y, int z) {
        int slot = slotOf(x >> SECTION_SHIFT, y >> SECTION_SHIFT, z >> SECTION_SHIFT);
        if (slot < 0) {
            return 0;
        }
        return bytes.getShort(slot * SLOT_BYTES + (inSection(0, y, z) >> 3)) & 0xFFFF;
    }

    /**
     * Whether the section at those section coordinates has changed since the grid counted {@code mark} changes
     * ({@link #changes}): its blocks read, cleared or flipped, or its slot taken by another section; a section the
     * grid does not hold never has.
     */
    boolean changedSince(int sectionX, int sectionY, int sectionZ, long mark) {
        int slot = slotOf(sectionX, sectionY, sectionZ);
        return slot >= 0 && changedSince(slot, mark);
    }

    /** Reads the section at those section coordinates from the level into its slot; nothing for one not held. */
    final void readSection(OcclusionGrid.Sections sections, int sectionX, int sectionY, int sectionZ) {
        int slot = slotOf(sectionX, sectionY, sectionZ);
        if (slot < 0) {
            return;
        }
        Arrays.fill(bits, 0L);
        sections.read(sectionX, sectionY, sectionZ, bits);
        readingLongs.put(0, bits);
        store(slot);
    }
}

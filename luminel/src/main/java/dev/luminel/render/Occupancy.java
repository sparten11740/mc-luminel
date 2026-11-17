package dev.luminel.render;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.LongBuffer;
import java.util.Arrays;
import java.util.function.BooleanSupplier;

/**
 * Which blocks stop light, one bit a block, as a visibility volume reads them ({@link VisibilityVolume}): round the
 * camera ({@link OcclusionGrid}) or in a ship's plot ({@link ShipGrid}). A section's bits fill a slot of
 * {@link #SLOT_BYTES}, a block's bit its number within its section ({@link #inSection}), the lowest bit of each byte
 * first, so a row of 16 blocks along x is two bytes. A slot waiting to be read again keeps its bits until it is. A grid
 * keeping tints holds each block's ({@link GlassTints}) for the few sections holding any, and every grid each block's
 * shape, for a block stopping light only in part ({@link BlockShapes}), for the sections holding any, a byte a block,
 * while it has room for them.
 */
abstract class Occupancy extends SectionSlots {
    /** A section's slot, in bytes: a bit a block. */
    static final int SLOT_BYTES = SECTION_VOLUME / Byte.SIZE;
    /** A section's bits as longs, which the level's reader fills. */
    static final int SECTION_LONGS = SECTION_VOLUME / Long.SIZE;
    /** The bytes of a section's shapes, where it holds any: a byte a block. */
    static final int SHAPE_BYTES = SECTION_VOLUME;

    /** A section's bits as the level's reader gives them, and the bytes read they go into. */
    private final long[] bits = new long[SECTION_LONGS];
    private final LongBuffer readingLongs = ByteBuffer.wrap(reading).order(ByteOrder.LITTLE_ENDIAN).asLongBuffer();
    /** Each slot's tints, a block's by its number in its section, null for a section without any; null if none kept. */
    private final int[][] tints;
    /** A section's tints as the level's reader gives them, or null for a grid keeping none. */
    private final int[] readingTints;
    /** Each slot's shapes' names ({@link BlockShapes}), a block's by its number in its section, null for none. */
    private final byte[][] shapes;
    /** A section's shapes as the level's reader gives them. */
    private final byte[] readingShapes = new byte[SHAPE_BYTES];
    /** How many slots hold shapes. */
    private int sectionsWithShapes;
    /** The shapes the names stand for. */
    private final BlockShapes named;
    /** Whether the grid has room for another section's shapes; a section refused them lets light through them. */
    private final BooleanSupplier roomForShapes;

    Occupancy(Layout layout, int slots, boolean keepsTints, BlockShapes named, BooleanSupplier roomForShapes) {
        super(layout, slots, SLOT_BYTES, false);
        tints = keepsTints ? new int[slots][] : null;
        readingTints = keepsTints ? new int[SECTION_VOLUME] : null;
        shapes = new byte[slots][];
        this.named = named;
        this.roomForShapes = roomForShapes;
    }

    /** The shapes the grid's names stand for. */
    final BlockShapes shapes() {
        return named;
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

    /** Notes a block's tint ({@link GlassTints}) by its coordinates, as {@link #set} notes whether it stops light. */
    public void setTint(int x, int y, int z, int tint) {
        int slot = slotOf(x >> SECTION_SHIFT, y >> SECTION_SHIFT, z >> SECTION_SHIFT);
        if (tints == null || slot < 0 || !isRead(slot)) {
            return;
        }
        int block = inSection(x, y, z);
        int[] section = tints[slot];
        if ((section == null ? GlassTints.NONE : section[block]) == tint) {
            return;
        }
        if (section == null) {
            section = new int[SECTION_VOLUME];
            tints[slot] = section;
        }
        section[block] = tint;
        if (tint == GlassTints.NONE && none(section)) {
            tints[slot] = null;
        }
        markChanged(slot);
    }

    /**
     * Notes a block's shape ({@link BlockShapes}) by its coordinates, as {@link #set} notes whether it stops light;
     * nothing where its section has no room for shapes.
     */
    public void setShape(int x, int y, int z, int shape) {
        int slot = slotOf(x >> SECTION_SHIFT, y >> SECTION_SHIFT, z >> SECTION_SHIFT);
        if (slot < 0 || !isRead(slot)) {
            return;
        }
        int block = inSection(x, y, z);
        byte[] section = shapes[slot];
        if ((section == null ? BlockShapes.NONE : section[block] & 0xFF) == shape) {
            return;
        }
        if (section == null && !roomForShapes.getAsBoolean()) {
            return;
        }
        if (section == null) {
            section = new byte[SHAPE_BYTES];
            keepShapes(slot, section);
        }
        section[block] = (byte) shape;
        if (shape == BlockShapes.NONE && none(section)) {
            keepShapes(slot, null);
        }
        markChanged(slot);
    }

    /** Puts a slot's shapes in place, null for none, keeping the count of slots holding any. */
    private void keepShapes(int slot, byte[] section) {
        sectionsWithShapes += (section != null ? 1 : 0) - (shapes[slot] != null ? 1 : 0);
        shapes[slot] = section;
    }

    /** Whether a section's shapes hold none. */
    private static boolean none(byte[] section) {
        for (byte shape : section) {
            if (shape != BlockShapes.NONE) {
                return false;
            }
        }
        return true;
    }

    /** Whether a section's tints hold none. */
    private static boolean none(int[] section) {
        for (int tint : section) {
            if (tint != GlassTints.NONE) {
                return false;
            }
        }
        return true;
    }

    /**
     * The tints of the section holding the block at those coordinates, by each block's number in it
     * ({@link #inSection}); null for a section holding none, one not held, or a grid keeping none.
     */
    final int[] tintsOf(int x, int y, int z) {
        int slot = slotOf(x >> SECTION_SHIFT, y >> SECTION_SHIFT, z >> SECTION_SHIFT);
        return tints == null || slot < 0 ? null : tints[slot];
    }

    /**
     * The shapes' names of the section holding the block at those coordinates, by each block's number in it
     * ({@link #inSection}); null for a section holding none, or one not held.
     */
    final byte[] shapesOf(int x, int y, int z) {
        int slot = slotOf(x >> SECTION_SHIFT, y >> SECTION_SHIFT, z >> SECTION_SHIFT);
        return slot < 0 ? null : shapes[slot];
    }

    /** How many sections held hold shapes, {@link #SHAPE_BYTES} each. */
    final int sectionsWithShapes() {
        return sectionsWithShapes;
    }

    /** Whether any section held between two blocks, given by their coordinates, holds a block that tints light. */
    final boolean anyTints(int leastX, int leastY, int leastZ, int mostX, int mostY, int mostZ) {
        return tints != null && anyHeld(tints, leastX, leastY, leastZ, mostX, mostY, mostZ);
    }

    /** Whether any section held between two blocks, given by their coordinates, holds a block with a shape. */
    final boolean anyShapes(int leastX, int leastY, int leastZ, int mostX, int mostY, int mostZ) {
        return sectionsWithShapes > 0 && anyHeld(shapes, leastX, leastY, leastZ, mostX, mostY, mostZ);
    }

    /** Whether any section held between two blocks, given by their coordinates, has its entry of {@code bySlot}. */
    private boolean anyHeld(Object[] bySlot, int leastX, int leastY, int leastZ, int mostX, int mostY, int mostZ) {
        int fromX = leastX >> SECTION_SHIFT;
        int fromY = leastY >> SECTION_SHIFT;
        int fromZ = leastZ >> SECTION_SHIFT;
        int acrossX = (mostX >> SECTION_SHIFT) - fromX + 1;
        int acrossY = (mostY >> SECTION_SHIFT) - fromY + 1;
        int count = acrossX * acrossY * ((mostZ >> SECTION_SHIFT) - fromZ + 1);
        for (int k = 0; k < count; k++) {
            int slot = slotOf(fromX + k % acrossX, fromY + k / acrossX % acrossY, fromZ + k / (acrossX * acrossY));
            if (slot >= 0 && bySlot[slot] != null) {
                return true;
            }
        }
        return false;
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
        if (readingTints != null) {
            Arrays.fill(readingTints, GlassTints.NONE);
        }
        Arrays.fill(readingShapes, (byte) BlockShapes.NONE);
        boolean tinted = sections.read(sectionX, sectionY, sectionZ, bits, readingTints, readingShapes);
        readingLongs.put(0, bits);
        storeTints(slot, tinted);
        storeShapes(slot);
        store(slot);
    }

    /**
     * Keeps the shapes just read in a slot, in its own array if it has one, none for a section without any or once the
     * grid has no room, marking the slot changed if they differ.
     */
    private void storeShapes(int slot) {
        boolean any = !none(readingShapes) && (shapes[slot] != null || roomForShapes.getAsBoolean());
        if (!any && shapes[slot] == null || any && Arrays.equals(shapes[slot], readingShapes)) {
            return;
        }
        if (any && shapes[slot] != null) {
            System.arraycopy(readingShapes, 0, shapes[slot], 0, SHAPE_BYTES);
        } else {
            keepShapes(slot, any ? readingShapes.clone() : null);
        }
        markChanged(slot);
    }

    /** Keeps the tints just read in a slot, none for a section without any, marking the slot changed if they differ. */
    private void storeTints(int slot, boolean tinted) {
        if (tints == null || !tinted && tints[slot] == null) {
            return;
        }
        if (!tinted) {
            tints[slot] = null;
            markChanged(slot);
            return;
        }
        if (!Arrays.equals(tints[slot], readingTints)) {
            tints[slot] = readingTints.clone();
            markChanged(slot);
        }
    }

    @Override
    void cleared(int slot) {
        if (tints != null) {
            tints[slot] = null;
        }
        keepShapes(slot, null);
    }
}

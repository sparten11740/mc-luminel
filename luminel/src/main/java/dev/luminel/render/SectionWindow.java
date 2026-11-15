package dev.luminel.render;

import java.util.Comparator;
import java.util.function.IntConsumer;
import java.util.function.LongSupplier;
import java.util.stream.IntStream;

/**
 * The window of sections round the camera that the client's grids of the level keep, the blocks that stop light
 * ({@link OcclusionGrid}) and the game's own light ({@link GameLightGrid}): 8 by 8 by 8 sections, 128 blocks a side,
 * from four sections before the camera's to three after it on each axis, so the camera is never nearer than 48 blocks
 * to its edge. Each section is held in a slot of its grid, {@code ((sy & 7) * 8 + (sz & 7)) * 8 + (sx & 7)} by its
 * section coordinates, so the slots are reused round the window like a torus: as the camera passes into another
 * section only the sections coming in take the slots of those going out, which their grid clears until they are read.
 * Sections are read nearest the camera first within a time budget each frame, at least one when any waits, and once
 * every section is read one more is read again each frame, in turn, as a safety net for any change its grid was not
 * told of. What a slot holds and whether it is read is its grid's own.
 */
final class SectionWindow {
    /** The window's edge, in sections. */
    static final int SECTIONS = 8;
    /** How many sections of the window lie before the camera's own on each axis; the rest, less one, after it. */
    static final int SECTIONS_BEFORE = 4;
    /** The slots of the window, one a section. */
    static final int SLOTS = SECTIONS * SECTIONS * SECTIONS;
    /** The window's offsets from its least corner, as slot-ordered numbers, nearest the camera's section first. */
    private static final int[] NEAREST_FIRST = IntStream.range(0, SLOTS).boxed()
        .sorted(Comparator.comparingInt(SectionWindow::distanceFromCamera)).mapToInt(Integer::intValue).toArray();

    /** A grid's slots as the window reads and moves them. */
    interface Slots {
        /** Whether a slot holds its section as read. */
        boolean isRead(int slot);

        /** How many slots wait to be read. */
        int waiting();

        /** Clears a slot whose section has just come into the window, to wait until it is read. */
        void entered(int slot);
    }

    /** Reads a section of the level into its slot, by its section coordinates. */
    interface Reader {
        void read(int sectionX, int sectionY, int sectionZ);
    }

    private final Slots slots;
    /** The window's least corner, in sections, once it follows a camera. */
    private int leastX;
    private int leastY;
    private int leastZ;
    private boolean placed;
    /** Where the safety net reads next, among the window's offsets nearest first. */
    private int checked;

    /** A window following no camera yet over a grid's slots. */
    SectionWindow(Slots slots) {
        this.slots = slots;
    }

    /** The slot of a section, by its section coordinates. */
    static int slot(int sectionX, int sectionY, int sectionZ) {
        return ((sectionY & (SECTIONS - 1)) * SECTIONS + (sectionZ & (SECTIONS - 1))) * SECTIONS
            + (sectionX & (SECTIONS - 1));
    }

    /**
     * Moves the window to keep the camera at that place, in world blocks, in its section four from the window's least
     * corner: the sections coming in take the slots of those going out, which their grid clears.
     */
    void follow(double x, double y, double z) {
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
                slots.entered(slot(sectionX, sectionY, sectionZ));
            }
        }
    }

    /** Whether the window holds that section, by its section coordinates. */
    boolean holds(int sectionX, int sectionY, int sectionZ) {
        return placed && within(sectionX - leastX, sectionY - leastY, sectionZ - leastZ);
    }

    /**
     * Reads sections from the level, nearest the camera first, while {@code clock} (in nanoseconds) says the budget
     * is not spent, at least one when any waits; once none waits, reads one again, in turn, as a safety net.
     */
    void update(Reader reader, long budgetNanos, LongSupplier clock) {
        if (!placed) {
            return;
        }
        if (slots.waiting() == 0) {
            checked = (checked + 1) % SLOTS;
            readOffset(reader, NEAREST_FIRST[checked]);
            return;
        }
        long deadline = clock.getAsLong() + budgetNanos;
        for (int at = nextWaiting(0); at < SLOTS; at = nextWaiting(at + 1)) {
            readOffset(reader, NEAREST_FIRST[at]);
            if (clock.getAsLong() >= deadline) {
                return;
            }
        }
    }

    /** Does something to the slot of each of a chunk's sections in the window. */
    void forColumn(int chunkX, int chunkZ, IntConsumer action) {
        if (!placed || chunkX - leastX < 0 || chunkX - leastX >= SECTIONS || chunkZ - leastZ < 0
            || chunkZ - leastZ >= SECTIONS) {
            return;
        }
        for (int sectionY = leastY; sectionY < leastY + SECTIONS; sectionY++) {
            action.accept(slot(chunkX, sectionY, chunkZ));
        }
    }

    /** The first offset waiting to be read, among the window's offsets nearest first from {@code from} on. */
    private int nextWaiting(int from) {
        int at = from;
        while (at < SLOTS && slots.isRead(slotOfOffset(NEAREST_FIRST[at]))) {
            at++;
        }
        return at;
    }

    /** Reads the section at that offset in the window into its slot. */
    private void readOffset(Reader reader, int offset) {
        reader.read(leastX + offset % SECTIONS, leastY + offset / (SECTIONS * SECTIONS),
            leastZ + offset / SECTIONS % SECTIONS);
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
        return (int) Math.floor(coordinate) >> SectionSlots.SECTION_SHIFT;
    }

    /** How far an offset in the window, numbered as its slot is, lies from the camera's section, squared. */
    private static int distanceFromCamera(int offset) {
        int x = offset % SECTIONS - SECTIONS_BEFORE;
        int y = offset / (SECTIONS * SECTIONS) - SECTIONS_BEFORE;
        int z = offset / SECTIONS % SECTIONS - SECTIONS_BEFORE;
        return x * x + y * y + z * z;
    }
}

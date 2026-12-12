package dev.luminel.render;

import java.util.Arrays;
import java.util.function.IntConsumer;

/**
 * The window of 8 by 8 by 8 sections round the camera, 128 blocks a side, that the client's grids of the level keep
 * ({@link OcclusionGrid}, {@link GameLightGrid}, {@link BlockLightSections}): four sections before the camera's and
 * three after on each axis, so the camera is never nearer than 48 blocks to its edge. A section's slot is
 * {@code ((sy & 7) * 8 + (sz & 7)) * 8 + (sx & 7)}, so the slots are reused round the window like a torus: as the
 * camera crosses into another section only the sections coming in take the slots of those going out, cleared until
 * read. Grids read the sections nearest the camera first, within a time budget a frame, and once all are read one
 * again a frame, in turn, as a safety net ({@link SectionSlots#readSections}).
 */
final class SectionWindow implements SectionSlots.Layout {
    /** The window's edge, in sections. */
    static final int SECTIONS = 8;
    /** How many sections of the window lie before the camera's own on each axis; the rest, less one, after it. */
    static final int SECTIONS_BEFORE = 4;
    /** The slots of the window, one a section. */
    static final int SLOTS = SECTIONS * SECTIONS * SECTIONS;
    /** The window's offsets from its least corner, as slot-ordered numbers, nearest the camera's section first. */
    private static final int[] NEAREST_FIRST = nearestFirst();

    /** Sort by squared distance, breaking ties by offset as the original slot order does. */
    private static int[] nearestFirst() {
        int[] offsets = new int[SLOTS];
        for (int offset = 0; offset < SLOTS; offset++) {
            offsets[offset] = distanceFromCamera(offset) * SLOTS + offset;
        }
        Arrays.sort(offsets);
        for (int at = 0; at < SLOTS; at++) {
            offsets[at] %= SLOTS;
        }
        return offsets;
    }

    /** The window's least corner, in sections, once it follows a camera. */
    private int leastX;
    private int leastY;
    private int leastZ;
    private boolean placed;

    /** The slot of a section, by its section coordinates. */
    static int slot(int sectionX, int sectionY, int sectionZ) {
        return ((sectionY & (SECTIONS - 1)) * SECTIONS + (sectionZ & (SECTIONS - 1))) * SECTIONS
            + (sectionX & (SECTIONS - 1));
    }

    /** Moves the window with the camera, at that place in world blocks, handing {@code entered} each slot coming in. */
    void follow(double x, double y, double z, IntConsumer entered) {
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
                entered.accept(slot(sectionX, sectionY, sectionZ));
            }
        }
    }

    /** Whether the window holds that section, by its section coordinates. */
    boolean holds(int sectionX, int sectionY, int sectionZ) {
        return placed && within(sectionX - leastX, sectionY - leastY, sectionZ - leastZ);
    }

    @Override
    public int slotOf(int sectionX, int sectionY, int sectionZ) {
        return holds(sectionX, sectionY, sectionZ) ? slot(sectionX, sectionY, sectionZ) : -1;
    }

    @Override
    public int sectionsInOrder() {
        return placed ? SLOTS : 0;
    }

    /** The section {@code n}-th nearest the camera's, the camera's own first. */
    @Override
    public void sectionInOrder(int n, int[] into) {
        int offset = NEAREST_FIRST[n];
        into[0] = leastX + offset % SECTIONS;
        into[1] = leastY + offset / (SECTIONS * SECTIONS);
        into[2] = leastZ + offset / SECTIONS % SECTIONS;
    }

    /** The section the window holds in a slot, its section coordinates into {@code into}. */
    void sectionInSlot(int slot, int[] into) {
        into[0] = leastX + ((slot % SECTIONS - leastX) & (SECTIONS - 1));
        into[1] = leastY + ((slot / (SECTIONS * SECTIONS) - leastY) & (SECTIONS - 1));
        into[2] = leastZ + ((slot / SECTIONS % SECTIONS - leastZ) & (SECTIONS - 1));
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

    /** Whether an offset from the window's least corner, in sections, lies within it. */
    private static boolean within(int offsetX, int offsetY, int offsetZ) {
        return offsetX >= 0 && offsetX < SECTIONS && offsetY >= 0 && offsetY < SECTIONS && offsetZ >= 0
            && offsetZ < SECTIONS;
    }

    /** The section a world coordinate falls in. */
    static int sectionOf(double coordinate) {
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

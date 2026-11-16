package dev.luminel.render;

import java.util.Comparator;
import java.util.function.IntConsumer;
import java.util.stream.IntStream;

/**
 * The window of sections round the camera that the client's grids of the level keep, the blocks that stop light
 * ({@link OcclusionGrid}), the game's own light ({@link GameLightGrid}) and the blocks packs give a light
 * ({@link BlockLightSections}): 8 by 8 by 8 sections, 128 blocks a side, from four sections before the camera's to
 * three after it on each axis, so the camera is never nearer than 48 blocks to its edge. Each section is held in a
 * slot of its grid, {@code ((sy & 7) * 8 + (sz & 7)) * 8 + (sx & 7)} by its section coordinates, so the slots are
 * reused round the window like a torus: as the camera passes into another section only the sections coming in take
 * the slots of those going out, which their grid clears until they are read. Its grids read their sections nearest
 * the camera first.
 */
final class SectionWindow implements SectionSlots.Layout {
    /** The window's edge, in sections. */
    static final int SECTIONS = 8;
    /** How many sections of the window lie before the camera's own on each axis; the rest, less one, after it. */
    static final int SECTIONS_BEFORE = 4;
    /** The slots of the window, one a section. */
    static final int SLOTS = SECTIONS * SECTIONS * SECTIONS;
    /** The window's offsets from its least corner, as slot-ordered numbers, nearest the camera's section first. */
    private static final int[] NEAREST_FIRST = IntStream.range(0, SLOTS).boxed()
        .sorted(Comparator.comparingInt(SectionWindow::distanceFromCamera)).mapToInt(Integer::intValue).toArray();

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

    /**
     * Moves the window to keep the camera at that place, in world blocks, in its section four from the window's least
     * corner: the sections coming in take the slots of those going out, which {@code entered} clears.
     */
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

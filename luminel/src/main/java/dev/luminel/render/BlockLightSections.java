package dev.luminel.render;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightPriority;
import dev.luminel.api.LuminelApi;
import dev.luminel.lights.BlockCells;
import dev.luminel.blocks.StateLight;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.LongSupplier;

/**
 * The blocks round the camera that resource packs give a light (docs/block-lights.md), and their lights as placed: the
 * sections of the window the client's grids keep ({@link SectionWindow}) are read within a time budget each frame, each
 * keeping the blocks found in it, and the lights of the nearest sections' blocks are placed through the API as the
 * owner {@value #OWNER}, a group a section, at low priority, so that a mod's own lights are drawn before them. Blocks
 * side by side along x that share a point light are lit as one segment, so a floor of lamps costs a light a row. At
 * most {@link #MOST_PLACED} are placed, the nearest sections' first, and chosen again as the camera moves; a section's
 * are taken away as it leaves the window or its chunk the level. Nothing is read or placed but within
 * {@link #WORK_NANOS} a frame, past which a section being read or sixteen lights being placed may run.
 */
public final class BlockLightSections {
    /** The mod id the lights are placed by. */
    public static final String OWNER = "luminel-blocks";
    /**
     * The most lights placed at once: four times the 256 a backend draws at most, so that those in sight are placed
     * however the camera turns, and few enough for each frame's ranking of them to cost little.
     */
    public static final int MOST_PLACED = 1024;
    /** The most lights kept of one section, in the order read, which bounds what the window holds. */
    public static final int MOST_IN_SECTION = 256;
    /** The time a frame may spend reading sections and placing lights, in nanoseconds: 0.3 ms. */
    static final long WORK_NANOS = 300_000L;
    /** How far the camera moves, in blocks, before the lights placed are chosen again, while there are too many. */
    static final double CHOSEN_AGAIN_AFTER = 4;
    /** How many lights are placed between two looks at the clock. */
    private static final int CLOCK_EVERY = 16;
    /** How many frames the report averages the cost over. */
    private static final int TIMED_FRAMES = 240;
    private static final double NANOS_PER_MILLI = 1_000_000.0;
    private static final int SECTION_BLOCKS = 16;
    private static final Run[] NO_RUNS = {};

    /** Reads the blocks of a section of the level that packs give a light, by its section coordinates. */
    public interface Sections {
        void read(int sectionX, int sectionY, int sectionZ, Found into);
    }

    /** The blocks found as a section is read, in rows along x. */
    public static final class Found {
        private final long[] blocks = new long[MOST_IN_SECTION];
        private final StateLight[] lights = new StateLight[MOST_IN_SECTION];
        /** How many blocks side by side each light is for. */
        private final int[] lengths = new int[MOST_IN_SECTION];
        private int count;
        private int blockCount;
        private boolean listed;
        /** Where the block that would lengthen the last light lies. */
        private int nextX;
        private int rowY;
        private int rowZ;

        /**
         * Adds a block with its light, lengthening the last light where the block lies beside its blocks and shares
         * it; past the most a section keeps, it is only noted.
         */
        public void add(int x, int y, int z, StateLight light) {
            listed = true;
            boolean beside = count > 0 && x == nextX && y == rowY && z == rowZ && lights[count - 1] == light;
            if (beside && light.joins()) {
                lengths[count - 1]++;
            } else if (count < MOST_IN_SECTION) {
                blocks[count] = BlockCells.of(x, y, z);
                lights[count] = light;
                lengths[count++] = 1;
            } else {
                return;
            }
            blockCount++;
            nextX = x + 1;
            rowY = y;
            rowZ = z;
        }

        private void clear() {
            count = 0;
            blockCount = 0;
            listed = false;
        }

        /** Notes a listed block that is given no light, shut in by solid blocks on every side. */
        public void shutIn() {
            listed = true;
        }
    }

    /** A state's light for so many blocks side by side along x. */
    private record Run(StateLight light, int length) {
    }

    /** A light placed, with the run it was made for. */
    private record Placed(LightHandle handle, Run run) {
    }

    /** What a slot of the window keeps of its section. */
    private static final class Section {
        boolean read;
        int x;
        int y;
        int z;
        /** Whether the section holds any listed block, so that a block changing in it has it read again. */
        boolean listed;
        /** Each light's first block, with the run it is for, and the blocks they are for between them. */
        long[] blocks = BlockCells.NONE;
        Run[] runs = NO_RUNS;
        int blockCount;
        LightGroup group;
        final Long2ObjectMap<Placed> placed = new Long2ObjectOpenHashMap<>(0);
        /** How many of its blocks' lights are to be placed, the nearest, and whether they are. */
        int wanted;
        boolean placedAsWanted = true;
        double distance;
    }

    private final LightOwner owner = LuminelApi.owner(OWNER);
    private final Section[] slots = new Section[SectionWindow.SLOTS];
    private int waiting = SectionWindow.SLOTS;
    private final SectionWindow window = new SectionWindow(new SectionWindow.Slots() {
        @Override
        public boolean isRead(int slot) {
            return slots[slot].read;
        }

        @Override
        public int waiting() {
            return waiting;
        }

        @Override
        public void entered(int slot) {
            forget(slot);
        }
    });
    private final Found found = new Found();
    /** The sections holding blocks, nearest the camera first, as last chosen from. */
    private final List<Section> nearestFirst = new ArrayList<>();
    /** Whether the blocks found have changed since the lights placed were chosen, and where the camera was then. */
    private boolean chooseAgain;
    private final double[] chosenAt = new double[3];
    /** The blocks found, the lights they are lit with, and how many of those are placed. */
    private int blocksFound;
    private int lightsFound;
    private int lightsPlaced;
    /** The cost of the frames being timed, and of those last timed, in nanoseconds: their sum and the longest. */
    private long timedSum;
    private long timedMost;
    private int timedFrames;
    private double averageMillis;
    private double mostMillis;

    public BlockLightSections() {
        Arrays.setAll(slots, slot -> new Section());
    }

    /** A frame seen from that place: reads sections and places lights within the frame's budget. */
    public void frame(Sections sections, double x, double y, double z, LongSupplier clock) {
        long started = clock.getAsLong();
        window.follow(x, y, z);
        window.update((sectionX, sectionY, sectionZ) -> read(sections, sectionX, sectionY, sectionZ), WORK_NANOS,
            clock);
        if (chooseAgain || lightsFound > MOST_PLACED && movedFar(x, y, z)) {
            choose(x, y, z);
        }
        place(x, y, z, started + WORK_NANOS, clock);
        time(clock.getAsLong() - started);
    }

    /** Has a block's section read again, if it holds listed blocks or the block's new state is {@code listed}. */
    public void blockChanged(int x, int y, int z, boolean listed) {
        int sectionX = x >> SectionSlots.SECTION_SHIFT;
        int sectionY = y >> SectionSlots.SECTION_SHIFT;
        int sectionZ = z >> SectionSlots.SECTION_SHIFT;
        if (!window.holds(sectionX, sectionY, sectionZ)) {
            return;
        }
        int slot = SectionWindow.slot(sectionX, sectionY, sectionZ);
        if (listed || slots[slot].listed) {
            readAgain(slot);
        }
    }

    /** Has a chunk's sections read again, as it arrives in the level. */
    public void chunkArrived(int chunkX, int chunkZ) {
        window.forColumn(chunkX, chunkZ, this::readAgain);
    }

    /** Takes a chunk's lights away, as it leaves the level. */
    public void chunkLeft(int chunkX, int chunkZ) {
        window.forColumn(chunkX, chunkZ, this::forget);
    }

    /** Takes every light away. */
    public void clear() {
        owner.clear();
        lightsPlaced = 0;
    }

    /** How many blocks with a light the sections read hold, with how many lights, and how many are placed. */
    public int blocksFound() {
        return blocksFound;
    }

    public int lightsFound() {
        return lightsFound;
    }

    public int lightsPlaced() {
        return lightsPlaced;
    }

    /** What is found and placed and what it cost a frame of late, for the status. */
    public String report() {
        return String.format(Locale.ROOT, "%d blocks found in %d of %d sections read, lit with %d lights, %d lights"
            + " placed, %.3f ms a frame (%.3f at most)", blocksFound, nearestFirst.size(),
            SectionWindow.SLOTS - waiting, lightsFound, lightsPlaced, averageMillis, mostMillis);
    }

    private void read(Sections sections, int sectionX, int sectionY, int sectionZ) {
        Section section = slots[SectionWindow.slot(sectionX, sectionY, sectionZ)];
        found.clear();
        sections.read(sectionX, sectionY, sectionZ, found);
        if (!section.read) {
            section.read = true;
            waiting--;
        }
        section.x = sectionX;
        section.y = sectionY;
        section.z = sectionZ;
        section.listed = found.listed;
        if (holdsFound(section)) {
            return;
        }
        blocksFound += found.blockCount - section.blockCount;
        lightsFound += found.count - section.blocks.length;
        section.blocks = Arrays.copyOf(found.blocks, found.count);
        section.runs = new Run[found.count];
        Arrays.setAll(section.runs, at -> new Run(found.lights[at], found.lengths[at]));
        section.blockCount = found.blockCount;
        section.placedAsWanted = false;
        chooseAgain = true;
    }

    /** Whether a section holds the lights just found, each for the same blocks. */
    private boolean holdsFound(Section section) {
        if (!Arrays.equals(section.blocks, 0, section.blocks.length, found.blocks, 0, found.count)) {
            return false;
        }
        for (int at = 0; at < found.count; at++) {
            if (section.runs[at].light != found.lights[at] || section.runs[at].length != found.lengths[at]) {
                return false;
            }
        }
        return true;
    }

    private void readAgain(int slot) {
        if (slots[slot].read) {
            slots[slot].read = false;
            waiting++;
        }
    }

    /** Empties a slot, its lights taken away, to wait until its section is read. */
    private void forget(int slot) {
        Section section = slots[slot];
        readAgain(slot);
        if (section.blocks.length > 0) {
            blocksFound -= section.blockCount;
            lightsFound -= section.blocks.length;
            section.blocks = BlockCells.NONE;
            section.runs = NO_RUNS;
            section.blockCount = 0;
            chooseAgain = true;
        }
        section.listed = false;
        takeAway(section);
    }

    private void takeAway(Section section) {
        if (!section.placed.isEmpty()) {
            section.group.clear();
            lightsPlaced -= section.placed.size();
            section.placed.clear();
        }
        section.wanted = 0;
        section.placedAsWanted = true;
    }

    private boolean movedFar(double x, double y, double z) {
        return Math.abs(x - chosenAt[0]) + Math.abs(y - chosenAt[1]) + Math.abs(z - chosenAt[2]) >= CHOSEN_AGAIN_AFTER;
    }

    /** Shares the lights that may be placed among the sections holding blocks, the nearest the camera first. */
    private void choose(double x, double y, double z) {
        chooseAgain = false;
        chosenAt[0] = x;
        chosenAt[1] = y;
        chosenAt[2] = z;
        nearestFirst.clear();
        for (Section section : slots) {
            if (section.blocks.length > 0) {
                section.distance = distance(section, x, y, z);
                nearestFirst.add(section);
            } else if (!section.placedAsWanted) {
                takeAway(section);
            }
        }
        nearestFirst.sort(Comparator.comparingDouble(section -> section.distance));
        int left = MOST_PLACED;
        for (Section section : nearestFirst) {
            int wanted = Math.min(section.blocks.length, left);
            left -= wanted;
            if (wanted != section.wanted || wanted < section.blocks.length) {
                section.wanted = wanted;
                section.placedAsWanted = false;
            }
        }
    }

    /** How far a place lies from a section's box, squared, in blocks. */
    private static double distance(Section section, double x, double y, double z) {
        double squared = 0;
        double[] place = {x, y, z};
        int[] least = {section.x, section.y, section.z};
        for (int axis = 0; axis < 3; axis++) {
            double low = least[axis] * SECTION_BLOCKS;
            double outside = Math.max(Math.max(low - place[axis], place[axis] - low - SECTION_BLOCKS), 0);
            squared += outside * outside;
        }
        return squared;
    }

    /** Places and takes away lights until each section has those wanted of it, or the clock passes the deadline. */
    private void place(double x, double y, double z, long deadline, LongSupplier clock) {
        for (Section section : nearestFirst) {
            if (!section.placedAsWanted && !place(section, x, y, z, deadline, clock)) {
                return;
            }
        }
    }

    /** Gives a section the lights wanted of it; whether it was done before the deadline. */
    private boolean place(Section section, double x, double y, double z, long deadline, LongSupplier clock) {
        Long2ObjectMap<Run> wanted = wanted(section, x, y, z);
        ObjectIterator<Long2ObjectMap.Entry<Placed>> placed = section.placed.long2ObjectEntrySet().iterator();
        while (placed.hasNext()) {
            Long2ObjectMap.Entry<Placed> light = placed.next();
            if (!light.getValue().run().equals(wanted.get(light.getLongKey()))) {
                light.getValue().handle().remove();
                placed.remove();
                lightsPlaced--;
            }
        }
        if (section.group == null) {
            section.group = owner.group().priority(LightPriority.LOW);
        }
        int sinceClock = 0;
        for (Long2ObjectMap.Entry<Run> light : wanted.long2ObjectEntrySet()) {
            long block = light.getLongKey();
            if (section.placed.containsKey(block)) {
                continue;
            }
            if (++sinceClock % CLOCK_EVERY == 0 && clock.getAsLong() >= deadline) {
                return false;
            }
            Run run = light.getValue();
            LightHandle handle = section.group.add(run.light().along(BlockCells.x(block), BlockCells.y(block),
                BlockCells.z(block), run.length()));
            section.placed.put(block, new Placed(handle, run));
            lightsPlaced++;
        }
        section.placedAsWanted = true;
        return true;
    }

    /** The lights wanted of a section, each by its first block: all, or the nearest that many. */
    private static Long2ObjectMap<Run> wanted(Section section, double x, double y, double z) {
        int count = section.blocks.length;
        long[] byDistance = new long[count];
        for (int at = 0; at < count; at++) {
            long block = section.blocks[at];
            float squared = (float) (square(BlockCells.x(block) + 0.5 - x) + square(BlockCells.y(block) + 0.5 - y)
                + square(BlockCells.z(block) + 0.5 - z));
            byDistance[at] = (long) Float.floatToIntBits(squared) << Integer.SIZE | at;
        }
        if (section.wanted < count) {
            Arrays.sort(byDistance);
        }
        Long2ObjectMap<Run> wanted = new Long2ObjectOpenHashMap<>(section.wanted);
        for (int nearest = 0; nearest < section.wanted; nearest++) {
            int at = (int) byDistance[nearest];
            wanted.put(section.blocks[at], section.runs[at]);
        }
        return wanted;
    }

    private static double square(double value) {
        return value * value;
    }

    private void time(long nanos) {
        timedSum += nanos;
        timedMost = Math.max(timedMost, nanos);
        if (++timedFrames == TIMED_FRAMES) {
            averageMillis = timedSum / NANOS_PER_MILLI / TIMED_FRAMES;
            mostMillis = timedMost / NANOS_PER_MILLI;
            timedSum = 0;
            timedMost = 0;
            timedFrames = 0;
        }
    }
}

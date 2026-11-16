package dev.luminel.lights;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeSet;

/**
 * The blocks the placed lights stand in for ({@link dev.luminel.api.Light#standingIn}): those each light lies in or
 * touches, worked out as it is placed or moved and never by the frame's choice, so the cap, sight and fades change
 * nothing here; and all of them together, with a count of how often that set changed, so the game's light without
 * them is worked out again only then.
 */
final class StandInPlaces {
    /** How near a block a light must come to touch it, in blocks, so a light on a machine's face counts for it. */
    static final double TOUCH = 1.0 / 64;
    /** How far in from each end blocks are found, in blocks, so a strip ending on a face skips the block past it. */
    static final double END_INSET = 2 * TOUCH;
    /** The longest stretch whose blocks are counted, in blocks, from its first end: a longer one's rest is passed. */
    static final int MOST_STRETCH = 256;
    /**
     * How long a light whose blocks changed must rest, in client ticks: one whose blocks change twice within it stands
     * in for nothing until it has rested, so a light carried along cannot have the game's light worked out every tick.
     */
    static final int SETTLE_TICKS = 20;

    /** How many lights stand in for each block. */
    private final Map<Long, Integer> lights = new HashMap<>();
    private int version;

    /**
     * The blocks a stretch lies in or touches, its ends given as x, y, z twice in level blocks: packed by
     * {@link BlockCells}, ascending, so stretches in the same blocks give equal arrays.
     */
    static long[] blocksOf(double[] given) {
        double[] ends = inset(given);
        double length = length(ends);
        double counted = Math.min(length, MOST_STRETCH);
        int pieces = Math.max(1, (int) Math.ceil(counted));
        double step = length == 0 ? 0 : counted / length / pieces;
        TreeSet<Long> blocks = new TreeSet<>();
        double[] piece = new double[6];
        for (int at = 0; at < pieces; at++) {
            for (int axis = 0; axis < 3; axis++) {
                piece[axis] = ends[axis] + (ends[axis + 3] - ends[axis]) * step * at;
                piece[axis + 3] = ends[axis] + (ends[axis + 3] - ends[axis]) * step * (at + 1);
            }
            addBlocksOf(piece, blocks);
        }
        return blocks.stream().mapToLong(Long::longValue).toArray();
    }

    /**
     * A stretch's ends each moved {@link #END_INSET} towards the other, or both to its middle where it is no longer
     * than twice that.
     */
    private static double[] inset(double[] ends) {
        double length = length(ends);
        double share = length > 2 * END_INSET ? END_INSET / length : 0.5;
        double[] inset = new double[6];
        for (int axis = 0; axis < 3; axis++) {
            double along = ends[axis + 3] - ends[axis];
            inset[axis] = ends[axis] + along * share;
            inset[axis + 3] = ends[axis + 3] - along * share;
        }
        return inset;
    }

    private static double length(double[] ends) {
        return Math.sqrt(square(ends[3] - ends[0]) + square(ends[4] - ends[1]) + square(ends[5] - ends[2]));
    }

    /** Adds the blocks a piece of a stretch, at most a block long, lies in or touches. */
    private static void addBlocksOf(double[] piece, Collection<Long> blocks) {
        int[] least = new int[3];
        int[] most = new int[3];
        for (int axis = 0; axis < 3; axis++) {
            least[axis] = (int) Math.floor(Math.min(piece[axis], piece[axis + 3]) - TOUCH);
            most[axis] = (int) Math.floor(Math.max(piece[axis], piece[axis + 3]) + TOUCH);
        }
        int[] block = new int[3];
        for (block[0] = least[0]; block[0] <= most[0]; block[0]++) {
            for (block[1] = least[1]; block[1] <= most[1]; block[1]++) {
                addTouched(piece, block, least[2], most[2], blocks);
            }
        }
    }

    /** Adds the blocks of a column along z, from {@code leastZ} to {@code mostZ}, that a piece lies in or touches. */
    private static void addTouched(double[] piece, int[] block, int leastZ, int mostZ, Collection<Long> blocks) {
        for (block[2] = leastZ; block[2] <= mostZ; block[2]++) {
            if (touches(piece, block)) {
                blocks.add(BlockCells.of(block[0], block[1], block[2]));
            }
        }
    }

    /** Whether a piece of a stretch comes within {@link #TOUCH} of a block's cube: the cube grown by it, in slabs. */
    private static boolean touches(double[] piece, int[] block) {
        double enters = 0;
        double leaves = 1;
        for (int axis = 0; axis < 3; axis++) {
            double from = piece[axis];
            double along = piece[axis + 3] - from;
            double low = block[axis] - TOUCH - from;
            double high = block[axis] + 1 + TOUCH - from;
            if (along == 0) {
                enters = low <= 0 && high >= 0 ? enters : 2;
            } else {
                enters = Math.max(enters, Math.min(low / along, high / along));
                leaves = Math.min(leaves, Math.max(low / along, high / along));
            }
        }
        return enters <= leaves;
    }

    private static double square(double value) {
        return value * value;
    }

    /** Counts a light standing in for those blocks. */
    void hold(long[] blocks) {
        for (long block : blocks) {
            if (lights.merge(block, 1, Integer::sum) == 1) {
                version++;
            }
        }
    }

    /** Counts a light no longer standing in for those blocks. */
    void release(long[] blocks) {
        for (long block : blocks) {
            if (lights.merge(block, -1, Integer::sum) == 0) {
                lights.remove(block);
                version++;
            }
        }
    }

    /** The blocks any light stands in for, each as {@link BlockCells} packs it. */
    Collection<Long> blocks() {
        return Collections.unmodifiableSet(lights.keySet());
    }

    /** How often the set of blocks has changed: the same count means the same blocks. */
    int version() {
        return version;
    }
}

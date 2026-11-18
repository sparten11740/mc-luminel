package dev.luminel.render;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * The shapes of the blocks that stop light only in part, as the occlusion grids hold them, a byte a block naming one
 * ({@link #NONE} for none): a snow layer's height, a slab's half, a stair's steps, a door's or trapdoor's plate. Each
 * is its boxes in sixteenths of a block, the largest box its open part holds, and a point in that open part, from
 * which the block's share of a light is worked out. A shape is named once, the first time a block shows it.
 */
final class BlockShapes {
    /** No shape: a block that lets light through, or stops it whole. */
    static final int NONE = 0;
    /** A box's bytes: its least corner and its most, x, y and z, in sixteenths of a block. */
    static final int BOX_BYTES = 6;
    /** The most shapes named, so that a byte holds each with a box for none and one for the whole block beside them. */
    static final int MOST = 254;
    /** A block's edge in sixteenths, the step of the boxes and of the points sampled for the open part. */
    private static final int SIXTEENTHS = 16;
    /** A nibble's bits, as an open box packs each end of each axis. */
    private static final int NIBBLE = 4;
    /**
     * The most boxes a shape's largest open box is looked for among, pairs of its ends along each axis; a shape of more
     * boxes, which no vanilla block has, keeps the box its open part fills.
     */
    private static final int MOST_CANDIDATES = 1 << 16;
    /**
     * The open box of a block filled by nothing: from 0 to 16 sixteenths along each axis, packed as
     * {@link #openBox} packs one.
     */
    static final int WHOLE_BOX = 0xF0F0F0;
    /** A box holding nothing, from the last sixteenth to the first along each axis, packed as {@link #openBox} does. */
    static final int NO_BOX = 0x0F0F0F;

    /** Each shape's boxes, by its name less one. */
    private final List<byte[]> boxes = new ArrayList<>();
    /** Each shape's open box ({@link #openBox}), and its open point in blocks from its block's least corner. */
    private final List<Integer> openBoxes = new ArrayList<>();
    private final List<double[]> openPoints = new ArrayList<>();
    /** The names of the shapes seen, by their boxes. */
    private final Map<String, Integer> names = new HashMap<>();

    /**
     * The name of the shape of those boxes, in sixteenths, six bytes a box ({@link #BOX_BYTES}), named now if new;
     * {@link #NONE} for boxes filling nothing or the whole block, or once every name is taken.
     */
    int nameOf(byte[] shape) {
        String key = Arrays.toString(shape);
        Integer known = names.get(key);
        if (known != null) {
            return known;
        }
        int open = openSixteenths(shape);
        if (open == 0 || open == SIXTEENTHS * SIXTEENTHS * SIXTEENTHS || boxes.size() >= MOST) {
            return NONE;
        }
        boxes.add(shape.clone());
        openBoxes.add(openBoxOf(shape));
        openPoints.add(openPoint(shape));
        names.put(key, boxes.size());
        return boxes.size();
    }

    /** A shape's boxes, six bytes a box in sixteenths of a block. */
    byte[] boxes(int name) {
        return boxes.get(name - 1);
    }

    /**
     * The largest box a shape's open part holds, its least and most sixteenth along each axis: along x its least in the
     * low nibble and its most, less one, in the high one, then y in the next byte and z in the third.
     */
    int openBox(int name) {
        return openBoxes.get(name - 1);
    }

    /** A point in a shape's open part, in blocks from its block's least corner: x, y, z. */
    double[] openPoint(int name) {
        return openPoints.get(name - 1);
    }

    /** Whether a point, in blocks from the block's least corner, lies within a box of the shape. */
    static boolean inside(byte[] shape, double x, double y, double z) {
        for (int box = 0; box < shape.length; box += BOX_BYTES) {
            if (inBox(shape, box, x, y, z)) {
                return true;
            }
        }
        return false;
    }

    /** Whether a point, in blocks from the block's least corner, lies within one box of a shape. */
    static boolean inBox(byte[] shape, int box, double x, double y, double z) {
        return x > shape[box] / (double) SIXTEENTHS && x < shape[box + 3] / (double) SIXTEENTHS
            && y > shape[box + 1] / (double) SIXTEENTHS && y < shape[box + 4] / (double) SIXTEENTHS
            && z > shape[box + 2] / (double) SIXTEENTHS && z < shape[box + 5] / (double) SIXTEENTHS;
    }

    /**
     * The largest box a shape's open part holds, packed as {@link #openBox} gives it: of the boxes whose ends lie on
     * the block's faces or its boxes', the one of most volume meeting none of its boxes, the first found of equals.
     */
    private static int openBoxOf(byte[] shape) {
        int[][] ends = {endsAlong(shape, 0), endsAlong(shape, 1), endsAlong(shape, 2)};
        int candidates = 1;
        for (int[] along : ends) {
            candidates *= along.length * along.length;
        }
        if (candidates > MOST_CANDIDATES) {
            return filledBoxOf(shape);
        }
        int[] box = new int[BOX_BYTES];
        int[] best = new int[BOX_BYTES];
        int bestVolume = 0;
        for (int pick = 0; pick < candidates; pick++) {
            int volume = candidate(ends, pick, box);
            if (volume > bestVolume && !meets(shape, box)) {
                bestVolume = volume;
                System.arraycopy(box, 0, best, 0, BOX_BYTES);
            }
        }
        return packed(best[0], best[1], best[2], best[3] - 1, best[4] - 1, best[5] - 1);
    }

    /** The box a shape's open sixteenth cubes fill, packed as {@link #openBox} gives it. */
    private static int filledBoxOf(byte[] shape) {
        int[] least = {SIXTEENTHS, SIXTEENTHS, SIXTEENTHS};
        int[] most = {0, 0, 0};
        for (int at = 0; at < SIXTEENTHS * SIXTEENTHS * SIXTEENTHS; at++) {
            int[] cube = {at % SIXTEENTHS, at / SIXTEENTHS % SIXTEENTHS, at / (SIXTEENTHS * SIXTEENTHS)};
            if (!inside(shape, sample(cube[0]), sample(cube[1]), sample(cube[2]))) {
                Arrays.setAll(least, axis -> Math.min(least[axis], cube[axis]));
                Arrays.setAll(most, axis -> Math.max(most[axis], cube[axis]));
            }
        }
        return packed(least[0], least[1], least[2], most[0], most[1], most[2]);
    }

    /** A box packed as {@link #openBox} gives it, from its least and most sixteenth cube along each axis. */
    private static int packed(int leastX, int leastY, int leastZ, int mostX, int mostY, int mostZ) {
        return (leastX | mostX << NIBBLE) | (leastY | mostY << NIBBLE) << Byte.SIZE
            | (leastZ | mostZ << NIBBLE) << 2 * Byte.SIZE;
    }

    /** The places along an axis, in sixteenths, where a box of the shape or the block itself ends, each once. */
    private static int[] endsAlong(byte[] shape, int axis) {
        TreeSet<Integer> ends = new TreeSet<>(List.of(0, SIXTEENTHS));
        for (int box = 0; box < shape.length; box += BOX_BYTES) {
            ends.add((int) shape[box + axis]);
            ends.add((int) shape[box + axis + 3]);
        }
        return ends.stream().mapToInt(Integer::intValue).toArray();
    }

    /**
     * Fills {@code box} with the candidate box numbered {@code pick}, a pair of ends along each axis; its volume in
     * cubic sixteenths, 0 where an end does not lie past the other.
     */
    private static int candidate(int[][] ends, int pick, int[] box) {
        int volume = 1;
        int rest = pick;
        for (int axis = 0; axis < 3; axis++) {
            int count = ends[axis].length;
            box[axis] = ends[axis][rest % count];
            box[axis + 3] = ends[axis][rest / count % count];
            rest /= count * count;
            volume *= Math.max(0, box[axis + 3] - box[axis]);
        }
        return volume;
    }

    /** Whether a box, in sixteenths, least corner then most, meets the inside of any of the shape's boxes. */
    private static boolean meets(byte[] shape, int[] box) {
        for (int at = 0; at < shape.length; at += BOX_BYTES) {
            boolean apart = false;
            for (int axis = 0; axis < 3; axis++) {
                apart |= shape[at + axis + 3] <= box[axis] || shape[at + axis] >= box[axis + 3];
            }
            if (!apart) {
                return true;
            }
        }
        return false;
    }

    /** How many of a block's sixteenth cubes a shape leaves open, by their middles. */
    private static int openSixteenths(byte[] shape) {
        int open = 0;
        for (int at = 0; at < SIXTEENTHS * SIXTEENTHS * SIXTEENTHS; at++) {
            open += inside(shape, sample(at % SIXTEENTHS), sample(at / SIXTEENTHS % SIXTEENTHS),
                sample(at / (SIXTEENTHS * SIXTEENTHS))) ? 0 : 1;
        }
        return open;
    }

    /**
     * The middle of a shape's open part: the mean of the open sixteenth cubes' middles, or where that falls within the
     * shape, as in an L of stairs, the open cube's middle nearest it.
     */
    private static double[] openPoint(byte[] shape) {
        double[] sum = new double[3];
        int count = 0;
        for (int at = 0; at < SIXTEENTHS * SIXTEENTHS * SIXTEENTHS; at++) {
            double[] middle = middleOf(at);
            if (!inside(shape, middle[0], middle[1], middle[2])) {
                Arrays.setAll(sum, axis -> sum[axis] + middle[axis]);
                count++;
            }
        }
        double[] mean = {sum[0] / count, sum[1] / count, sum[2] / count};
        return inside(shape, mean[0], mean[1], mean[2]) ? nearestOpen(shape, mean) : mean;
    }

    /** The middle of the open sixteenth cube nearest a point. */
    private static double[] nearestOpen(byte[] shape, double[] point) {
        double[] nearest = null;
        double best = Double.MAX_VALUE;
        for (int at = 0; at < SIXTEENTHS * SIXTEENTHS * SIXTEENTHS; at++) {
            double[] middle = middleOf(at);
            double apart = squared(middle, point);
            if (apart < best && !inside(shape, middle[0], middle[1], middle[2])) {
                best = apart;
                nearest = middle;
            }
        }
        return nearest;
    }

    /** The middle of a block's sixteenth cube by its number, x fastest. */
    private static double[] middleOf(int at) {
        return new double[] {sample(at % SIXTEENTHS), sample(at / SIXTEENTHS % SIXTEENTHS),
            sample(at / (SIXTEENTHS * SIXTEENTHS))};
    }

    /** The middle of the sixteenth along an axis, in blocks. */
    private static double sample(int sixteenth) {
        return (sixteenth + 0.5) / SIXTEENTHS;
    }

    private static double squared(double[] a, double[] b) {
        double x = a[0] - b[0];
        double y = a[1] - b[1];
        double z = a[2] - b[2];
        return x * x + y * y + z * z;
    }
}

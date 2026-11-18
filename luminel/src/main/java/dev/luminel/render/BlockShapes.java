package dev.luminel.render;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The shapes of the blocks that stop light only in part, as the occlusion grids hold them, a byte a block naming one
 * ({@link #NONE} for none): a snow layer's height, a slab's half, a stair's steps, a door's or trapdoor's plate. Each
 * is its boxes in sixteenths of a block, the box its open part fills, and a point in that open part, from which the
 * block's share of a light is worked out. A shape is named once, the first time a block shows it.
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
     * The box a shape's open part fills, the least and most sixteenth of its open cubes along each axis: along x its
     * least in the low nibble and its most, less one, in the high one, then y in the next byte and z in the third.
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

    /** The box a shape's open sixteenth cubes fill, packed as {@link #openBox} gives it. */
    private static int openBoxOf(byte[] shape) {
        int[] least = {SIXTEENTHS, SIXTEENTHS, SIXTEENTHS};
        int[] most = {0, 0, 0};
        for (int at = 0; at < SIXTEENTHS * SIXTEENTHS * SIXTEENTHS; at++) {
            int[] cube = {at % SIXTEENTHS, at / SIXTEENTHS % SIXTEENTHS, at / (SIXTEENTHS * SIXTEENTHS)};
            if (!inside(shape, sample(cube[0]), sample(cube[1]), sample(cube[2]))) {
                Arrays.setAll(least, axis -> Math.min(least[axis], cube[axis]));
                Arrays.setAll(most, axis -> Math.max(most[axis], cube[axis]));
            }
        }
        int packed = 0;
        for (int axis = 0; axis < 3; axis++) {
            packed |= (least[axis] | most[axis] << NIBBLE) << axis * Byte.SIZE;
        }
        return packed;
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

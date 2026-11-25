package dev.luminel.render;

import dev.luminel.Luminel;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntPredicate;

/**
 * The shapes of the blocks that stop light only in part, as the occlusion grids hold them, a byte a block naming one
 * ({@link #NONE} for none): a snow layer's height, a slab's half, a stair's steps, a door's or trapdoor's plate. Each
 * is its boxes in sixteenths of a block, the quarters of each face of the block its open part touches, how much of the
 * block is open, and the points in that open part from which the block's share of a light is worked out, and those on
 * each side for one whose open part wraps it. A shape is named once, the first time a block shows it.
 */
final class BlockShapes {
    /** No shape: a block that lets light through, or stops it whole. */
    static final int NONE = 0;
    /** A box's bytes: its least corner and its most, x, y and z, in sixteenths of a block. */
    static final int BOX_BYTES = 6;
    /** The most shapes named; a block of a shape past them lets light through. */
    static final int MOST = 255;
    /** Every quarter of every face of a block, as {@link #openQuarters} gives those an open part touches. */
    static final int ALL_QUARTERS = 0xFFFFFF;
    /** The quarters of a face, and the bits they take of {@link #openQuarters} for each face. */
    static final int QUARTERS = 4;
    /** The most a byte holds, standing for the whole block open. */
    private static final int FULL = 255;
    /** A block's edge in sixteenths, the step of the boxes and of the points sampled for the open part. */
    private static final int SIXTEENTHS = 16;
    /** The sixteenth cubes of a block. */
    private static final int CUBES = SIXTEENTHS * SIXTEENTHS * SIXTEENTHS;
    /** How much farther than the nearest, in squared blocks, an open cube's middle may lie and count as as near. */
    private static final double TIED = 1e-9;
    /**
     * The most open points a shape keeps, the first by number; no vanilla shape has as many, which would cost it its
     * mirror symmetry.
     */
    static final int MOST_POINTS = 32;
    /** The sides a wrapping shape's share is kept for ({@link #sidePoints}): less x, more x, less z, more z. */
    static final int SIDES = 4;

    /**
     * Each shape's boxes, by its name less one, in arrays of room for every name, each entry written once as its shape
     * is named and never after, so a worker may read the shapes named before its work was handed over.
     */
    private final byte[][] boxes = new byte[MOST][];
    /** Each shape's open quarters ({@link #openQuarters}) and open share ({@link #openShare}), by its name less one. */
    private final int[] openQuarters = new int[MOST];
    private final int[] openShares = new int[MOST];
    /** Each shape's open points in blocks from its block's least corner ({@link #openPoints}). */
    private final double[][][] openPoints = new double[MOST][][];
    /** Each wrapping shape's open points on each side ({@link #sidePoints}), null for any other. */
    private final double[][][][] sidePoints = new double[MOST][][][];
    /** How many shapes are named. */
    private int named;
    /** The names of the shapes seen, by their boxes. */
    private final Map<String, Integer> names = new HashMap<>();
    /** Where the warning goes that the last name is taken. */
    private final Consumer<String> warn;

    /** Shapes named as blocks show them, warning in the log once the last name is taken. */
    BlockShapes() {
        this(Luminel.LOGGER::warn);
    }

    /** Shapes named as blocks show them, the warning that the last name is taken given to {@code warn}. */
    BlockShapes(Consumer<String> warn) {
        this.warn = warn;
    }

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
        if (open == 0 || open == CUBES || named >= MOST) {
            return NONE;
        }
        boxes[named] = shape.clone();
        openQuarters[named] = openQuartersOf(shape);
        openShares[named] = Math.max(1, (open * FULL + CUBES / 2) / CUBES);
        openPoints[named] = openPointsOf(shape);
        sidePoints[named] = within(shape, meanOpen(shape, all -> true)) ? sidePointsOf(shape) : null;
        named++;
        names.put(key, named);
        if (named == MOST) {
            warn.accept("Luminel has named the most block shapes it can, " + MOST
                + ": blocks of shapes it meets from now on in this level cast no shadow");
        }
        return named;
    }

    /** A shape's boxes, six bytes a box in sixteenths of a block. */
    byte[] boxes(int name) {
        return boxes[name - 1];
    }

    /**
     * The quarters of the block's faces a shape's open part touches, {@link #QUARTERS} bits a face: the lesser face
     * along x, then the greater, then y's and z's likewise; within a face the quarter by the halves of the two other
     * axes, the lesser axis the low bit, its upper half 1. Two neighbours' open parts meet across a face where the
     * quarters they touch on it share one.
     */
    int openQuarters(int name) {
        return openQuarters[name - 1];
    }

    /** How much of the block a shape leaves open, a byte, at least 1: 255 would be all of it. */
    int openShare(int name) {
        return openShares[name - 1];
    }

    /**
     * The points in a shape's open part its block's share of a light is the mean over, in blocks from its block's least
     * corner, x, y, z each: the middle of its open part, or where that falls within the shape, as round a lectern's
     * post, the middles of the open sixteenth cubes nearest it, which keep a shape its own mirror image seen alike
     * from every side.
     */
    double[][] openPoints(int name) {
        return openPoints[name - 1];
    }

    /**
     * Whether a shape's open part wraps it, the middle of that part lying within it, as round a lectern's post, an end
     * portal frame's eye or a piston head's arm: then its block's share is kept for each side too.
     */
    boolean wraps(int name) {
        return sidePoints[name - 1] != null;
    }

    /**
     * The points a wrapping shape's share on one side ({@link #SIDES}) is the mean over, in blocks from its block's
     * least corner: the middle of its open part in that half of the block, or where that falls within the shape, the
     * open sixteenth cubes of that half nearest it.
     */
    double[][] sidePoints(int name, int side) {
        return sidePoints[name - 1][side];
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

    /** The quarters of the block's faces a shape's open sixteenth cubes touch, packed as {@link #openQuarters} does. */
    private static int openQuartersOf(byte[] shape) {
        int quarters = 0;
        for (int at = 0; at < CUBES; at++) {
            int[] cube = {at % SIXTEENTHS, at / SIXTEENTHS % SIXTEENTHS, at / (SIXTEENTHS * SIXTEENTHS)};
            if (!inside(shape, sample(cube[0]), sample(cube[1]), sample(cube[2]))) {
                quarters |= quartersTouched(cube);
            }
        }
        return quarters;
    }

    /** The quarters of the block's faces a sixteenth cube lies against, packed as {@link #openQuarters} gives them. */
    private static int quartersTouched(int[] cube) {
        int quarters = 0;
        for (int axis = 0; axis < 3; axis++) {
            int first = (axis + 1) % 3;
            int second = (axis + 2) % 3;
            int lesser = Math.min(first, second);
            int greater = Math.max(first, second);
            int quarter = cube[lesser] / (SIXTEENTHS / 2) | cube[greater] / (SIXTEENTHS / 2) << 1;
            int lowFace = 2 * axis;
            quarters |= (cube[axis] == 0 ? 1 : 0) << lowFace * QUARTERS + quarter;
            quarters |= (cube[axis] == SIXTEENTHS - 1 ? 1 : 0) << (lowFace + 1) * QUARTERS + quarter;
        }
        return quarters;
    }

    /** How many of a block's sixteenth cubes a shape leaves open, by their middles. */
    private static int openSixteenths(byte[] shape) {
        int open = 0;
        for (int at = 0; at < CUBES; at++) {
            open += inside(shape, sample(at % SIXTEENTHS), sample(at / SIXTEENTHS % SIXTEENTHS),
                sample(at / (SIXTEENTHS * SIXTEENTHS))) ? 0 : 1;
        }
        return open;
    }

    /** A shape's open points, as {@link #openPoints} gives them. */
    private static double[][] openPointsOf(byte[] shape) {
        return pointsAmong(shape, all -> true);
    }

    /** A wrapping shape's open points on each side, as {@link #sidePoints} gives them. */
    private static double[][][] sidePointsOf(byte[] shape) {
        double[][][] sides = new double[SIDES][][];
        for (int side = 0; side < SIDES; side++) {
            int axis = side < 2 ? 0 : 2;
            boolean more = side % 2 == 1;
            sides[side] = pointsAmong(shape, at -> along(at, axis) >= SIXTEENTHS / 2 == more);
        }
        return sides;
    }

    /**
     * The open points among the sixteenth cubes {@code among} takes: the middle of those open, or where that falls
     * within the shape, the open ones nearest it; the shape's open points where none of them is open.
     */
    private static double[][] pointsAmong(byte[] shape, IntPredicate among) {
        double[] mean = meanOpen(shape, among);
        if (Double.isNaN(mean[0])) {
            return openPointsOf(shape);
        }
        return within(shape, mean) ? nearestOpen(shape, mean, among) : new double[][] {mean};
    }

    /** The mean of the middles of the open sixteenth cubes {@code among} takes, in blocks. */
    private static double[] meanOpen(byte[] shape, IntPredicate among) {
        double[] sum = new double[3];
        int count = 0;
        for (int at = 0; at < CUBES; at++) {
            double[] middle = middleOf(at);
            if (among.test(at) && !within(shape, middle)) {
                Arrays.setAll(sum, axis -> sum[axis] + middle[axis]);
                count++;
            }
        }
        return new double[] {sum[0] / count, sum[1] / count, sum[2] / count};
    }

    /**
     * The middles of the open sixteenth cubes {@code among} takes nearest a point, at most {@link #MOST_POINTS}, the
     * first by number.
     */
    private static double[][] nearestOpen(byte[] shape, double[] point, IntPredicate among) {
        double best = Double.MAX_VALUE;
        for (int at = 0; at < CUBES; at++) {
            double[] middle = middleOf(at);
            best = !among.test(at) || within(shape, middle) ? best : Math.min(best, squared(middle, point));
        }
        List<double[]> nearest = new ArrayList<>();
        for (int at = 0; at < CUBES && nearest.size() < MOST_POINTS; at++) {
            double[] middle = middleOf(at);
            if (among.test(at) && squared(middle, point) <= best + TIED && !within(shape, middle)) {
                nearest.add(middle);
            }
        }
        return nearest.toArray(double[][]::new);
    }

    /** Whether a point, in blocks, lies within a shape. */
    private static boolean within(byte[] shape, double[] point) {
        return inside(shape, point[0], point[1], point[2]);
    }

    /** A sixteenth cube's place along an axis, 0 to 15, by its number. */
    private static int along(int at, int axis) {
        return axis == 0 ? at % SIXTEENTHS : axis == 1 ? at / SIXTEENTHS % SIXTEENTHS : at / (SIXTEENTHS * SIXTEENTHS);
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

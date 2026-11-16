package dev.luminel.backend;

import dev.luminel.lights.DrawnLight;

/**
 * Where a backend whose shadows count the block a light lies in, as Veil's do, may draw a facing light from, so that
 * its own block hides nothing, as our renderer's never does. Such a backend draws a facing light from a little behind
 * it, so that the surface a strip lies on is lit round it; but a march that ends in a block that stops light finds
 * every pixel hidden, and behind a strip on a wall lies the wall. So the light is drawn from as far behind as lies
 * clear of such blocks: the whole way in the open, just before the wall where one stands behind it, and from nowhere
 * at all, which a backend takes as no shadows, when it is set into a block itself.
 */
public final class ClearOfBlocks {
    /**
     * How far in from each end a strip's ends are tested, in blocks, at most half its length: a strip run into a room's
     * corner ends on the face of the wall it meets, whose block a test at the end itself would find, as our renderer's
     * own takes a light within a quarter block of a solid face to shine from beyond it.
     */
    static final double END_INSET = 0.25;
    /**
     * How many times the span between a place that is clear and one that is not is halved, to find where a wall
     * behind a strip begins: eight finds it to within a five-hundredth of a block over the half block searched.
     */
    static final int SEARCH_STEPS = 8;
    /**
     * How far short of the wall behind it a strip is drawn from, in blocks: near enough that the surface it lies on,
     * just behind its plane, shows no dark seam along it, and far enough that a march's rounding stays out of the wall.
     */
    static final double WALL_MARGIN = 1.0 / 128;

    private ClearOfBlocks() {
    }

    /** Whether the block at a place in the world stops light, the place in world blocks. */
    public interface Blocks {
        boolean stopsLight(double x, double y, double z);
    }

    /**
     * How far behind a facing light it may be drawn from, in blocks along its facing, so that its ends, each {@link
     * #END_INSET} in, and its middle lie in blocks that let light through: {@code furthest} where that is clear, or
     * else {@link #WALL_MARGIN} short of the wall found between it and {@code nearest}; NaN when even {@code nearest},
     * the least it may be, is not clear. It asks of three places at most {@link #SEARCH_STEPS} and two times each, so
     * thirty blocks a light at most and three in the open.
     */
    public static double behind(DrawnLight light, double furthest, double nearest, Blocks blocks) {
        if (clear(light, furthest, blocks)) {
            return furthest;
        }
        if (!clear(light, nearest, blocks)) {
            return Double.NaN;
        }
        double open = nearest;
        double shut = furthest;
        for (int step = 0; step < SEARCH_STEPS; step++) {
            double middle = (open + shut) / 2;
            if (clear(light, middle, blocks)) {
                open = middle;
            } else {
                shut = middle;
            }
        }
        return Math.max(nearest, open - WALL_MARGIN);
    }

    /**
     * Whether a facing light's ends, each {@link #END_INSET} in, and its middle, all moved {@code behind} it, lie in
     * blocks that let light through.
     */
    private static boolean clear(DrawnLight light, double behind, Blocks blocks) {
        double alongX = light.x2() - light.x1();
        double alongY = light.y2() - light.y1();
        double alongZ = light.z2() - light.z1();
        double length = Math.sqrt(alongX * alongX + alongY * alongY + alongZ * alongZ);
        double in = length == 0 ? 0 : Math.min(END_INSET, length / 2) / length;
        return clearAt(light, in, behind, blocks) && clearAt(light, 1 - in, behind, blocks)
            && clearAt(light, 0.5, behind, blocks);
    }

    /** Whether the point that share of the way along a facing light, moved {@code behind} it, lets light through. */
    private static boolean clearAt(DrawnLight light, double share, double behind, Blocks blocks) {
        return !blocks.stopsLight(light.x1() + (light.x2() - light.x1()) * share - light.facingX() * behind,
            light.y1() + (light.y2() - light.y1()) * share - light.facingY() * behind,
            light.z1() + (light.z2() - light.z1()) * share - light.facingZ() * behind);
    }
}

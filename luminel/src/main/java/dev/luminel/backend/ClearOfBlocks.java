package dev.luminel.backend;

import dev.luminel.lights.DrawnLight;

/**
 * How far behind a facing light a backend whose shadows count the light's own block, as Veil's do, may draw it from.
 * Such a backend draws a strip from a little behind so the surface it lies on is lit, but a march ending in a solid
 * block finds every pixel hidden; so the light is drawn from as far behind as lies clear: the whole way in the open,
 * just short of a wall behind it, and from nowhere (no shadows) when set into a block.
 */
public final class ClearOfBlocks {
    /**
     * How far in from each end a strip's ends are tested, in blocks, at most half its length, so a strip run into a
     * corner does not find the wall it ends on.
     */
    static final double END_INSET = 0.25;
    /** How many times the span between clear and not is halved to find where a wall behind a strip begins. */
    static final int SEARCH_STEPS = 8;
    /**
     * How far short of the wall behind it a strip is drawn from, in blocks: near enough that its surface shows no dark
     * seam, far enough that a march's rounding stays out of the wall.
     */
    static final double WALL_MARGIN = 1.0 / 128;

    private ClearOfBlocks() {
    }

    /** Whether the block at a place in the world stops light, the place in world blocks. */
    public interface Blocks {
        boolean stopsLight(double x, double y, double z);
    }

    /**
     * How far behind a facing light it may be drawn from, in blocks, with its inset ends and middle clear:
     * {@code furthest} where clear, else {@link #WALL_MARGIN} short of the wall found between it and {@code nearest};
     * NaN when even {@code nearest} is not clear.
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

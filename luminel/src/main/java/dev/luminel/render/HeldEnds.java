package dev.luminel.render;

import dev.luminel.lights.DrawnLight;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongPredicate;

/**
 * Where each light placed standing in is drawn: at its ends as set, or where it was last drawn while a block it came
 * to lie in, or lies in no longer, gives off light the terrain does not show yet ({@link StandIns#showsLightOf}), so a
 * run lengthened over a block placed in the same tick lengthens as the picture shows that block. Kept by the light,
 * the same object every frame.
 */
final class HeldEnds implements LightBlocks.Ends {
    /** Where a light was last drawn, the blocks it stood in for there, the frame it was last seen and whether held. */
    private static final class Drawn {
        final double[] ends = new double[6];
        long[] blocks;
        long frame;
        boolean held;
    }

    private final Map<DrawnLight, Drawn> drawn = new IdentityHashMap<>();
    private long frame;

    /**
     * Takes a frame's lights: each placed standing in is drawn where set, or where it was last drawn if it has moved
     * and {@code shown} fails for a block it stands in for there or here but not both; lights gone are forgotten.
     */
    void frame(List<? extends DrawnLight> lights, LongPredicate shown) {
        frame++;
        for (DrawnLight light : lights) {
            if (light.placedStandingIn()) {
                place(light, shown);
            }
        }
        drawn.values().removeIf(last -> last.frame != frame);
    }

    private void place(DrawnLight light, LongPredicate shown) {
        Drawn last = drawn.computeIfAbsent(light, placed -> new Drawn());
        last.frame = frame;
        long[] blocks = light.standInBlocks();
        boolean moved = last.blocks != null && !lies(light, last.ends);
        last.held = moved && !shownApart(blocks, last.blocks, shown);
        if (!last.held) {
            AS_SET.into(light, last.ends);
            last.blocks = blocks;
        }
    }

    @Override
    public void into(DrawnLight light, double[] ends) {
        Drawn last = drawn.get(light);
        if (last != null && last.held) {
            System.arraycopy(last.ends, 0, ends, 0, last.ends.length);
        } else {
            AS_SET.into(light, ends);
        }
    }

    /** Whether the frame last taken draws that light where it was drawn before, not where it is set. */
    boolean holds(DrawnLight light) {
        Drawn last = drawn.get(light);
        return last != null && last.held;
    }

    /** Forgets every light, as the level or the renderer goes. */
    void clear() {
        drawn.clear();
    }

    /** Whether a light lies at those ends, as set. */
    private static boolean lies(DrawnLight light, double[] ends) {
        return light.x1() == ends[0] && light.y1() == ends[1] && light.z1() == ends[2] && light.x2() == ends[3]
            && light.y2() == ends[4] && light.z2() == ends[5];
    }

    /** Whether {@code shown} holds for each block one of two ascending arrays holds and the other does not. */
    private static boolean shownApart(long[] one, long[] other, LongPredicate shown) {
        return shownOutside(one, other, shown) && shownOutside(other, one, shown);
    }

    /** Whether {@code shown} holds for each of some blocks not among others. */
    private static boolean shownOutside(long[] blocks, long[] others, LongPredicate shown) {
        for (long block : blocks) {
            if (Arrays.binarySearch(others, block) < 0 && !shown.test(block)) {
                return false;
            }
        }
        return true;
    }
}

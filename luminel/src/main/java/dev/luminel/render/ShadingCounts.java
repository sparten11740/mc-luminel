package dev.luminel.render;

import java.util.Arrays;
import java.util.StringJoiner;

/**
 * How many frames our renderer lit by each light shader, and how many of those at half the resolution, since the
 * status last read them: the share of a scene's frames each shader draws.
 */
final class ShadingCounts {
    private final long[] frames = new long[DepthGpu.Shading.values().length];
    private final long[] atHalf = new long[DepthGpu.Shading.values().length];

    /** Counts a frame lit by that shader, at half the resolution or not. */
    void count(DepthGpu.Shading shading, boolean half) {
        frames[shading.ordinal()]++;
        atHalf[shading.ordinal()] += half ? 1 : 0;
    }

    /** Each shader's frames by its name, those at half the resolution where any were, then counts afresh. */
    String take() {
        StringJoiner said = new StringJoiner(", ");
        for (DepthGpu.Shading shading : DepthGpu.Shading.values()) {
            long half = atHalf[shading.ordinal()];
            said.add(shading.said + " " + frames[shading.ordinal()] + (half > 0 ? " (" + half + " at half)" : ""));
        }
        Arrays.fill(frames, 0);
        Arrays.fill(atHalf, 0);
        return said.toString();
    }
}

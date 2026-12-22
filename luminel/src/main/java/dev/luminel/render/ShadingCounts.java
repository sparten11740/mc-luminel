package dev.luminel.render;

import java.util.StringJoiner;

/**
 * How many frames our renderer lit by each light shader, how many of those at only some pixels ({@link LightDetail}),
 * said to be at half as when every 2nd was the only choice, and how many split by distance: the share of a scene's
 * frames each shader draws, read through windows each reader keeps, so one reader's read cuts no other's.
 */
public final class ShadingCounts {
    /** What the status adds to a shader's name for a frame split by distance, its near pixels drawn once. */
    static final String SPLIT = " split";

    private final long[] frames = new long[DepthGpu.Shading.values().length];
    private final long[] atHalf = new long[DepthGpu.Shading.values().length];
    private long split;

    /** Counts a frame lit by that shader, at only some pixels or not, split by distance or not. */
    void count(DepthGpu.Shading shading, boolean half, boolean splitByDistance) {
        frames[shading.ordinal()]++;
        atHalf[shading.ordinal()] += half ? 1 : 0;
        split += splitByDistance ? 1 : 0;
    }

    /** A window onto the counts for one reader, opening now. */
    Window window() {
        return new Window();
    }

    /** The frames counted since it opened or its reader last took them, which no other reader's read changes. */
    public final class Window {
        private final long[] framesBefore = frames.clone();
        private final long[] halfBefore = atHalf.clone();
        private long splitBefore = split;

        private Window() {
        }

        /**
         * Each shader's frames in the window by its name, those at only some pixels where any were, then those split
         * by distance where any were.
         */
        public String peek() {
            StringJoiner said = new StringJoiner(", ");
            for (DepthGpu.Shading shading : DepthGpu.Shading.values()) {
                int at = shading.ordinal();
                long counted = frames[at] - framesBefore[at];
                long half = atHalf[at] - halfBefore[at];
                said.add(shading.said + " " + counted + (half > 0 ? " (" + half + " at half)" : ""));
            }
            if (split > splitBefore) {
                said.add("split by distance " + (split - splitBefore));
            }
            return said.toString();
        }

        /** As {@link #peek}, then opens the next window from now. */
        public String take() {
            String said = peek();
            System.arraycopy(frames, 0, framesBefore, 0, frames.length);
            System.arraycopy(atHalf, 0, halfBefore, 0, atHalf.length);
            splitBefore = split;
            return said;
        }
    }
}

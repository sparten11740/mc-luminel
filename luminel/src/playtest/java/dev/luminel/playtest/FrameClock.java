package dev.luminel.playtest;

import dev.blockpilot.api.Fields;
import dev.luminel.LuminelClient;
import dev.luminel.lights.DrawnLight;
import java.util.Arrays;
import java.util.List;

/**
 * How long frames take with no GPU timer running, by the wall clock between them: on macOS a timer query makes the
 * frame wait for the GPU, so a timed frame takes about the CPU's and the GPU's time added.
 */
final class FrameClock implements LuminelClient.FrameWatcher {
    /** The most frames recorded, ten seconds at 1000 frames a second. */
    private static final int MOST_FRAMES = 10_000;
    private static final double NANOS_PER_MILLI = 1_000_000.0;
    private static final double P95 = 0.95;

    private final long[] at = new long[MOST_FRAMES];
    private int frames;

    @Override
    public void frame(float partialTick, List<? extends DrawnLight> lights) {
        if (frames < MOST_FRAMES) {
            at[frames++] = System.nanoTime();
        }
    }

    /** The frames between the first and the last recorded, and their average, 95th percentile and longest times. */
    Fields summary() {
        int gaps = frames - 1;
        if (gaps < 1) {
            return new Fields().put("frames", 0);
        }
        long[] lengths = new long[gaps];
        for (int i = 0; i < gaps; i++) {
            lengths[i] = at[i + 1] - at[i];
        }
        Arrays.sort(lengths);
        return new Fields().put("frames", gaps)
            .put("avg_ms", (at[gaps] - at[0]) / NANOS_PER_MILLI / gaps)
            .put("p95_ms", lengths[(int) Math.min(gaps - 1, Math.ceil(gaps * P95) - 1)] / NANOS_PER_MILLI)
            .put("max_ms", lengths[gaps - 1] / NANOS_PER_MILLI);
    }
}

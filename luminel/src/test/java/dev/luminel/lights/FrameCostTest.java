package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.LightOwner;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.Arrays;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfEnvironmentVariable;

/**
 * What choosing each frame's lights costs the main thread with many placed: lamps two blocks apart round the camera,
 * each a group, of one owner or four, the camera gliding over them, half in sight. It prints the timings in the
 * thread's own processor time; the bound is far above any reading, as the build machine is shared.
 */
@DisabledIfEnvironmentVariable(named = "CI", matches = "true",
    disabledReason = "a shared CI runner misses the time bound at random; the local gate keeps it")
class FrameCostTest {
    /** How far the frames' game draws the world, in blocks: twelve chunks. */
    private static final double VIEW_DISTANCE = 192;
    /** Frames drawn before the timing starts, for the JIT, and frames timed. */
    private static final int WARM_UP_FRAMES = 300;
    private static final int TIMED_FRAMES = 300;
    private static final int FRAMES_A_TICK = 3;
    /** Choices of an owner's lights in play made before the timing starts, and choices timed. */
    private static final int WARM_UP_CHOICES = 50;
    private static final int CHOICES = 50;
    /** How far the camera moves a frame, in blocks. */
    private static final double GLIDE = 0.1;
    private static final double SPACING = 2;
    private static final int BACKEND_CAP = 256;
    /** The most the median frame may take, in milliseconds: far over what a laptop reads. */
    private static final double MOST_MILLIS = 10;
    /** On Windows the CPU clock can tick only every 15.625 ms. Average consecutive readings there. */
    private static final int PER_SAMPLE = System.getProperty("os.name").startsWith("Windows") ? 10 : 1;
    private static final String SAMPLE = PER_SAMPLE == 1 ? "" : " (means of " + PER_SAMPLE + ")";
    private static final double NANOS_A_MILLI = 1e6;
    /** Sight of everything east of the camera, as a frustum sees half the lights round it. */
    private static final Sight EAST = (minX, minY, minZ, maxX, maxY, maxZ) -> maxX > 0;
    private static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();

    @Test
    void oneOwnersLampsAreChosenFromCheaply() {
        for (int lamps : new int[] {1024, 4096, 16384}) {
            assertCheap(lamps, 1);
        }
    }

    @Test
    void fourOwnersLampsAreChosenFromCheaply() {
        assertCheap(16384, 4);
    }

    @Test
    void oneOwnersLampsPastItsCapAreChosenAgainCheaply() {
        for (int lamps : new int[] {16384, LightRegistry.MOST_KEPT_PER_OWNER}) {
            assertChosenAgainCheaply(lamps);
        }
    }

    /** Fails if the median frame choosing again from that many lamps of one owner takes more than the bound. */
    private static void assertChosenAgainCheaply(int lamps) {
        LightRegistry registry = TestEngine.freshRegistry();
        place(lamps, 1);
        long[] nanos = new long[CHOICES / PER_SAMPLE];
        for (int choice = 0; choice < WARM_UP_CHOICES + CHOICES; choice++) {
            for (int tick = 0; tick < InPlay.CHOSEN_AGAIN_TICKS; tick++) {
                registry.tick(true);
            }
            double cameraX = InPlay.CHOSEN_AGAIN_BLOCKS * (choice % 50) - 100;
            Viewpoint view = new Viewpoint(cameraX, 1.5, 0, 0F, VIEW_DISTANCE, EAST);
            long start = THREADS.getCurrentThreadCpuTime();
            registry.frame(view, BACKEND_CAP, LightKind.all());
            registry.noteShown(light -> true);
            if (choice >= WARM_UP_CHOICES) {
                nanos[(choice - WARM_UP_CHOICES) / PER_SAMPLE] += THREADS.getCurrentThreadCpuTime() - start;
            }
        }
        averageAndSort(nanos);
        double median = nanos[nanos.length / 2] / NANOS_A_MILLI;
        System.out.printf(Locale.ROOT, "%d lamps of one owner, chosen again every frame%s: median %.3f ms,"
            + " slowest %.3f ms%n", lamps, SAMPLE, median, nanos[nanos.length - 1] / NANOS_A_MILLI);
        assertTrue(median < MOST_MILLIS, lamps + " lamps took " + median + " ms a choice");
    }

    /** Fails if the median frame choosing from that many lamps of that many owners takes more than the bound. */
    private static void assertCheap(int lamps, int owners) {
        LightRegistry registry = TestEngine.freshRegistry();
        place(lamps, owners);
        long[] nanos = new long[TIMED_FRAMES / PER_SAMPLE];
        long[] tickNanos = new long[TIMED_FRAMES / FRAMES_A_TICK / PER_SAMPLE];
        for (int frame = 0; frame < WARM_UP_FRAMES + TIMED_FRAMES; frame++) {
            int timed = frame - WARM_UP_FRAMES;
            long ticked = frame % FRAMES_A_TICK == 0 ? timedTick(registry) : -1;
            if (ticked >= 0 && timed >= 0) {
                tickNanos[timed / FRAMES_A_TICK / PER_SAMPLE] += ticked;
            }
            float partialTick = (frame % FRAMES_A_TICK) / (float) FRAMES_A_TICK;
            double cameraX = GLIDE * (frame % 2000) - 100;
            Viewpoint view = new Viewpoint(cameraX, 1.5, 0, partialTick, VIEW_DISTANCE, EAST);
            long start = THREADS.getCurrentThreadCpuTime();
            registry.frame(view, BACKEND_CAP, LightKind.all());
            registry.noteShown(light -> true);
            if (timed >= 0) {
                nanos[timed / PER_SAMPLE] += THREADS.getCurrentThreadCpuTime() - start;
            }
        }
        averageAndSort(nanos);
        averageAndSort(tickNanos);
        double median = nanos[nanos.length / 2] / NANOS_A_MILLI;
        System.out.printf(Locale.ROOT, "%d lamps of %d owners, %d placed%s: frame median %.3f ms, 99th %.3f ms, slowest"
            + " %.3f ms; tick median %.3f ms%n", lamps, owners, registry.count(), SAMPLE, median,
            nanos[nanos.length * 99 / 100] / NANOS_A_MILLI, nanos[nanos.length - 1] / NANOS_A_MILLI,
            tickNanos[tickNanos.length / 2] / NANOS_A_MILLI);
        assertTrue(median < MOST_MILLIS, lamps + " lamps took " + median + " ms a frame");
    }

    /** The sorted per-operation costs, each sample averaged over the same number of frames, ticks or choices. */
    private static void averageAndSort(long[] samples) {
        Arrays.setAll(samples, i -> samples[i] / PER_SAMPLE);
        Arrays.sort(samples);
    }

    /** Ticks the registry, and how long that took the thread, in nanoseconds. */
    private static long timedTick(LightRegistry registry) {
        long start = THREADS.getCurrentThreadCpuTime();
        registry.tick(true);
        return THREADS.getCurrentThreadCpuTime() - start;
    }

    /** That many lamps on a square round the origin, two blocks apart, shared in turn among that many owners. */
    private static void place(int lamps, int owners) {
        LightOwner[] mods = new LightOwner[owners];
        for (int owner = 0; owner < owners; owner++) {
            mods[owner] = LuminelApi.owner("lamps-" + owner);
        }
        int side = (int) Math.ceil(Math.sqrt(lamps));
        for (int lamp = 0; lamp < lamps; lamp++) {
            double x = (lamp % side - side / 2) * SPACING + 0.5;
            double z = (lamp / side - side / 2) * SPACING + 0.5;
            int color = 0x404040 | (lamp * 0x9E3779B1 & 0xBFBFBF);
            mods[lamp % owners].newHandleGroup().add(PointLight.at(x, 1.5, z).color(color).reach(8));
        }
    }
}

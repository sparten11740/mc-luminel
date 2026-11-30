package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntConsumer;
import org.junit.jupiter.api.Test;

/**
 * What setting lights every tick costs the main thread: as many lamps as a frame looks at of one mod, each setting its
 * light every tick as the guide's lamp does, by index or by key, or one group setting all their lights by key from a
 * map built each tick or by place, from lights built each tick or kept, timed in the thread's CPU time so a loaded
 * machine does not fail it, the time and the garbage a light printed. The bound is far above any reading; it catches a
 * set that has stopped being one write, or one look-up, a light.
 */
class SetCostTest {
    /** The lamps, each a group of its own: the most of one mod's lights a frame looks at. */
    private static final int LAMPS = LightRegistry.MOST_LIGHTS_PER_OWNER;
    /** Ticks set before the timing starts, for the JIT, and ticks timed. */
    private static final int WARM_UP_TICKS = 400;
    private static final int TIMED_TICKS = 200;
    /** The most the median tick's sets may take, in milliseconds: over ten times what a laptop reads. */
    private static final double MOST_MILLIS = 5;
    private static final double NANOS_A_MILLI = 1e6;
    private static final ThreadMXBean THREADS = (ThreadMXBean) ManagementFactory.getThreadMXBean();

    private final LightRegistry registry = TestEngine.freshRegistry();
    private final LightOwner owner = LuminelApi.owner("lamps-mod");

    /** A lamp's key, as a mod keys a light by its block: a value compared by its fields. */
    private record Lamp(int x, int y, int z) {
    }

    @Test
    void everyLampSettingTheSameLightEachTickTakesLittleOfATick() {
        List<LightGroup> lamps = lamps();
        assertCheap("every lamp setting the same light", tick -> setEvery(lamps, 0xFFAA33));
    }

    @Test
    void everyLampSettingALightRecolouredEachTickTakesLittleOfATick() {
        List<LightGroup> lamps = lamps();
        assertCheap("every lamp setting a light recoloured", tick -> setEvery(lamps, recoloured(tick)));
    }

    @Test
    void everyLampSettingItsLightByKeyEachTickTakesLittleOfATick() {
        List<LightGroup> lamps = lamps();
        assertCheap("every lamp setting its light by key", tick -> setEveryByKey(lamps, recoloured(tick)));
    }

    @Test
    void oneGroupSettingEveryLampsLightByKeyEachTickTakesLittleOfATick() {
        LightGroup all = owner.group().lease(20);
        assertCheap("one group setting every lamp's light by key", tick -> all.set(byKey(recoloured(tick))));
    }

    @Test
    void oneGroupSettingEveryLampsLightByPlaceEachTickTakesLittleOfATick() {
        LightGroup all = owner.group().lease(20);
        assertCheap("one group setting every lamp's light by place", tick -> all.setByPlace(lights(recoloured(tick))));
    }

    @Test
    void oneGroupSettingTheSameLightsByPlaceEachTickTakesLittleOfATick() {
        LightGroup all = owner.group().lease(20);
        List<Light> kept = lights(0xFFAA33);
        assertCheap("one group setting the same lights by place", tick -> all.setByPlace(kept));
    }

    /** As many lamps as a frame looks at of one mod, each a leased group of its own. */
    private List<LightGroup> lamps() {
        List<LightGroup> lamps = new ArrayList<>(LAMPS);
        for (int lamp = 0; lamp < LAMPS; lamp++) {
            lamps.add(owner.group().lease(20));
        }
        return lamps;
    }

    /**
     * Fails if the median tick of the sets, given the tick, takes more than the bound, and prints what that and the
     * median tick's garbage, building the lights among it, are a light.
     */
    private void assertCheap(String what, IntConsumer setTick) {
        for (int tick = 0; tick < WARM_UP_TICKS; tick++) {
            setTick.accept(tick);
            registry.tick();
        }
        long[] nanos = new long[TIMED_TICKS];
        long[] bytes = new long[TIMED_TICKS];
        for (int tick = 0; tick < TIMED_TICKS; tick++) {
            long start = THREADS.getCurrentThreadCpuTime();
            long allocated = THREADS.getCurrentThreadAllocatedBytes();
            setTick.accept(tick);
            nanos[tick] = THREADS.getCurrentThreadCpuTime() - start;
            bytes[tick] = THREADS.getCurrentThreadAllocatedBytes() - allocated;
            registry.tick();
        }
        Arrays.sort(nanos);
        Arrays.sort(bytes);
        double median = nanos[TIMED_TICKS / 2] / NANOS_A_MILLI;
        System.out.printf(Locale.ROOT, "%s, %d lights: median tick %.3f ms, %.0f ns and %.0f bytes a light%n", what,
            LAMPS, median, median * NANOS_A_MILLI / LAMPS, (double) bytes[TIMED_TICKS / 2] / LAMPS);
        assertTrue(median < MOST_MILLIS, what + " took " + median + " ms a tick");
        assertEquals(LAMPS, registry.count(), "every lamp lit");
    }

    /** A colour changing with the tick. */
    private static int recoloured(int tick) {
        return 0xFF0000 | (tick & 0xFF) << 8;
    }

    /** One client tick of every lamp setting its light, built as the guide's lamp builds it. */
    private static void setEvery(List<LightGroup> lamps, int colour) {
        for (int lamp = 0; lamp < lamps.size(); lamp++) {
            lamps.get(lamp).set(List.of(lampLight(lamp, colour)));
        }
    }

    /** One client tick of every lamp setting its light by its block, as a mod keying its lights does. */
    private static void setEveryByKey(List<LightGroup> lamps, int colour) {
        for (int lamp = 0; lamp < lamps.size(); lamp++) {
            lamps.get(lamp).set(Map.of(new Lamp(lamp % 64, 64, lamp / 64), lampLight(lamp, colour)));
        }
    }

    /** Every lamp's light by its block, in a map built afresh, as a mod gathering its lights each tick builds one. */
    private static Map<Lamp, Light> byKey(int colour) {
        Map<Lamp, Light> lights = new HashMap<>(2 * LAMPS);
        for (int lamp = 0; lamp < LAMPS; lamp++) {
            lights.put(new Lamp(lamp % 64, 64, lamp / 64), lampLight(lamp, colour));
        }
        return lights;
    }

    /** Every lamp's light, in a list built afresh. */
    private static List<Light> lights(int colour) {
        List<Light> lights = new ArrayList<>(LAMPS);
        for (int lamp = 0; lamp < LAMPS; lamp++) {
            lights.add(lampLight(lamp, colour));
        }
        return lights;
    }

    /** A lamp's light, in the middle of its block in a square of 64 a side, as the guide's lamp builds it. */
    private static Light lampLight(int lamp, int colour) {
        return PointLight.at(lamp % 64 + 0.5, 64.5, lamp / 64 + 0.5).colour(colour).reach(14);
    }
}

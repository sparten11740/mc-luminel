package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntUnaryOperator;
import org.junit.jupiter.api.Test;

/**
 * What setting lights every client tick costs the client's main thread: as many lamps as a frame looks at of one mod's
 * lights, each setting its one light every tick through the API as the guide's lamp does, the light built afresh each
 * time. The bound is far above any reading, as the machine running the build is shared; it catches a set that has
 * stopped being a write a light, as one scanning the group or the owner's lights would.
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

    @Test
    void everyLampSettingTheSameLightEachTickTakesLittleOfATick() {
        assertCheap("the same light", tick -> 0xFFAA33);
    }

    @Test
    void everyLampSettingALightRecolouredEachTickTakesLittleOfATick() {
        assertCheap("a light recoloured", tick -> 0xFF0000 | (tick & 0xFF) << 8);
    }

    /** Fails if the median tick of every lamp setting its light, coloured by the tick, takes more than the bound. */
    private static void assertCheap(String what, IntUnaryOperator colourAt) {
        LightRegistry registry = TestEngine.freshRegistry();
        LightOwner owner = LuminelApi.owner("lamps-mod");
        List<LightGroup> lamps = new ArrayList<>(LAMPS);
        for (int lamp = 0; lamp < LAMPS; lamp++) {
            lamps.add(owner.group().lease(20));
        }
        for (int tick = 0; tick < WARM_UP_TICKS; tick++) {
            setEvery(lamps, colourAt.applyAsInt(tick));
            registry.tick();
        }
        long[] nanos = new long[TIMED_TICKS];
        for (int tick = 0; tick < TIMED_TICKS; tick++) {
            long start = System.nanoTime();
            setEvery(lamps, colourAt.applyAsInt(tick));
            nanos[tick] = System.nanoTime() - start;
            registry.tick();
        }
        Arrays.sort(nanos);
        double median = nanos[TIMED_TICKS / 2] / NANOS_A_MILLI;
        assertTrue(median < MOST_MILLIS, LAMPS + " lamps setting " + what + " took " + median + " ms a tick");
        assertEquals(LAMPS, registry.count(), "every lamp lit");
    }

    /** One client tick of every lamp setting its light, built as the guide's lamp builds it. */
    private static void setEvery(List<LightGroup> lamps, int colour) {
        for (int lamp = 0; lamp < lamps.size(); lamp++) {
            Light light = PointLight.at(lamp % 64 + 0.5, 64.5, lamp / 64 + 0.5).colour(colour).reach(14);
            lamps.get(lamp).set(List.of(light));
        }
    }
}

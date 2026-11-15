package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

/**
 * The API before and as Luminel starts, in order, as a game goes through it: before, nothing is drawn, malformed mod
 * ids are refused and calls from any thread are kept, a group's lights given all at once by position; as Luminel
 * starts, what the calls left is handed over, groups' settings first, shadows among them where a group gave them (the
 * engine holds the default), removed lights left out; after, lights are placed on the client's main thread only,
 * while the status may be read on any, and Luminel starts only once.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class BeforeStartTest {
    /** What the engine Luminel starts was handed, call by call. */
    private static final List<String> HANDED = new ArrayList<>();
    private static LightHandle kept;
    private static LightHandle removed;
    private static LightGroup strip;

    @Test
    @Order(1)
    void beforeLuminelStartsNothingIsDrawn() {
        LightStatus status = LuminelApi.status();
        assertFalse(LuminelApi.drawing());
        assertEquals("none", status.backend());
        assertEquals(0, status.maxLights());
        assertEquals(Set.of(), status.kinds());
    }

    @Test
    @Order(2)
    void aMalformedModIdIsRefused() {
        for (String modId : new String[] {null, "", "g", "MyMod", "my mod", "1mymod"}) {
            assertThrows(IllegalArgumentException.class, () -> LuminelApi.owner(modId), String.valueOf(modId));
        }
    }

    @Test
    @Order(3)
    void callsBeforeLuminelStartsAreKeptFromAnyThread() throws InterruptedException {
        LightGroup panel = LuminelApi.owner("mymod").group().priority(LightPriority.HIGH).lease(20).shadows(false);
        Thread loading = new Thread(() -> removed = panel.add(PointLight.at(1, 2, 3)));
        loading.start();
        loading.join();
        LuminelApi.owner("mymod").group().priority(LightPriority.LOW);
        kept = panel.add(PointLight.at(4, 5, 6));
        kept.set(PointLight.at(7, 8, 9));
        removed.remove();
        assertTrue(removed.removed());
        assertFalse(kept.removed());
    }

    @Test
    @Order(4)
    void aGroupsLightsGivenAllAtOnceBeforeLuminelStartsAreKeptByPosition() {
        strip = LuminelApi.owner("mymod").group();
        strip.set(List.of(PointLight.at(10, 0, 0), PointLight.at(11, 0, 0), PointLight.at(12, 0, 0)));
        strip.set(List.of(PointLight.at(13, 0, 0), PointLight.at(14, 0, 0)));
        assertEquals(PointLight.at(7, 8, 9), kept.light());
        assertNull(removed.light());
    }

    @Test
    @Order(5)
    void asLuminelStartsWhatWasCalledIsHandedOverSettingsFirst() {
        LuminelApi.start(new RecordingEngine());
        assertEquals(List.of("priority HIGH", "follow null", "shadows false", "lease 20", "priority LOW", "follow null",
            "add PointLight[7.0 8.0 9.0, #FFFFFF, intensity 1.0, reach 8.0]",
            "add PointLight[13.0 0.0 0.0, #FFFFFF, intensity 1.0, reach 8.0]",
            "add PointLight[14.0 0.0 0.0, #FFFFFF, intensity 1.0, reach 8.0]"), HANDED);
        assertTrue(LuminelApi.drawing());
        strip.set(List.of());
        assertEquals("set 0 lights", HANDED.get(HANDED.size() - 1));
    }

    @Test
    @Order(6)
    void afterLuminelStartsLightsArePlacedOnTheClientsMainThreadOnly() throws InterruptedException {
        AtomicReference<Throwable> placing = new AtomicReference<>();
        AtomicReference<Boolean> reading = new AtomicReference<>();
        Thread other = new Thread(() -> {
            reading.set(LuminelApi.drawing());
            placing.set(assertThrows(IllegalStateException.class, () -> kept.set(PointLight.at(0, 0, 0))));
        });
        other.start();
        other.join();
        assertTrue(reading.get());
        assertTrue(placing.get() instanceof IllegalStateException);
        kept.remove();
        assertEquals("remove", HANDED.get(HANDED.size() - 1));
    }

    @Test
    @Order(7)
    void luminelStartsOnlyOnce() {
        assertThrows(IllegalStateException.class, () -> LuminelApi.start(new RecordingEngine()));
    }

    /** An engine that notes what it is handed, and says it draws. */
    private static final class RecordingEngine implements LightEngine {
        @Override
        public void add(LightGroup group, LightHandle handle, Light light) {
            HANDED.add("add " + light);
        }

        @Override
        public void set(LightHandle handle, Light light) {
            HANDED.add("set " + light);
        }

        @Override
        public void set(LightGroup group, List<? extends Light> lights) {
            HANDED.add("set " + lights.size() + " lights");
        }

        @Override
        public Light light(LightHandle handle) {
            return null;
        }

        @Override
        public void remove(LightHandle handle) {
            HANDED.add("remove");
        }

        @Override
        public boolean removed(LightHandle handle) {
            return false;
        }

        @Override
        public void clear(LightGroup group) {
            HANDED.add("clear group");
        }

        @Override
        public void clear(LightOwner owner) {
            HANDED.add("clear owner");
        }

        @Override
        public void priority(LightGroup group, LightPriority priority) {
            HANDED.add("priority " + priority);
        }

        @Override
        public void follow(LightGroup group, PoseSource pose) {
            HANDED.add("follow " + pose);
        }

        @Override
        public void lease(LightGroup group, int ticks) {
            HANDED.add("lease " + ticks);
        }

        @Override
        public void renew(LightGroup group) {
            HANDED.add("renew");
        }

        @Override
        public void shadows(LightGroup group, boolean on) {
            HANDED.add("shadows " + on);
        }

        @Override
        public LightStatus status() {
            return LightStatus.none().backend("recording").drawing(true).maxLights(1).kinds(Set.of(PointLight.class));
        }
    }
}

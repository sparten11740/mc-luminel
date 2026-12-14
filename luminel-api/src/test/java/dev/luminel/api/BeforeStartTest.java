package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.engine.EngineSide;
import dev.luminel.testkit.TestLuminel;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

/**
 * The API before, as and after Luminel starts, in order: calls before are kept from any thread (flashes let go) and
 * handed over as it starts, marks and settings first and removed lights and stopped drawings left out; after, lights
 * are placed on the main thread only, marks said and groups made and set on any until their first light, and Luminel
 * starts only once.
 */
@Tag("startsApi")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class BeforeStartTest {
    /** The test kit Luminel starts as, which notes what it is handed. */
    private static TestLuminel luminel;
    private static LightHandle kept;
    private static LightHandle removed;
    private static LightGroup strip;
    /** A drawing after the lights handed over before Luminel starts, and one stopped before then. */
    private static LitDrawing drawing;
    private static LitDrawing stopped;

    @Test
    @Order(1)
    void beforeLuminelStartsNothingIsDrawn() {
        LightStatus status = LuminelApi.status();
        assertFalse(LuminelApi.drawing());
        assertEquals("none", status.backend());
        assertEquals(OptionalInt.empty(), status.maxLights());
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
        HandleLightGroup panel = LuminelApi.owner("mymod").newHandleGroup().priority(LightPriority.HIGH).lease(20)
            .shadows(false);
        Thread loading = new Thread(() -> removed = panel.add(PointLight.at(1, 2, 3)));
        loading.start();
        loading.join();
        Thread marking = new Thread(() -> LuminelApi.owner("mymod").marksFullBright(true));
        marking.start();
        marking.join();
        LuminelApi.owner("mymod").newGroup().priority(LightPriority.LOW);
        panel.flash(PointLight.at(0, 0, 0), 5);
        drawing = LuminelApi.drawAfterLights(frame -> { });
        stopped = LuminelApi.drawAfterLights(frame -> { });
        stopped.remove();
        assertFalse(drawing.calledThisFrame(), "nothing is drawn before Luminel starts");
        kept = panel.add(PointLight.at(4, 5, 6));
        kept.set(PointLight.at(7, 8, 9));
        panel.lease(30).smooth(false);
        removed.remove();
        assertTrue(removed.removed());
        assertFalse(kept.removed());
        assertFalse(kept.drawn(), "nothing is drawn before Luminel starts");
        assertEquals(0F, kept.visibility(), "nothing is drawn before Luminel starts");
    }

    @Test
    @Order(4)
    void aGroupsLightsGivenAllAtOnceBeforeLuminelStartsAreKeptByIndex() {
        strip = LuminelApi.owner("mymod").newGroup();
        strip.set(List.of(PointLight.at(10, 0, 0), PointLight.at(11, 0, 0), PointLight.at(12, 0, 0)));
        strip.set(List.of(PointLight.at(13, 0, 0), PointLight.at(14, 0, 0)));
        assertEquals(Optional.of(PointLight.at(7, 8, 9)), kept.light());
        assertEquals(Optional.empty(), removed.light());
        assertFalse(strip.drawn(0));
        assertEquals(0F, strip.visibility(0));
        assertEquals(LightState.NONE, strip.state(0), "no light is placed before Luminel starts");
        assertFalse(strip.inSight(0));
    }

    @Test
    @Order(5)
    void aKeyedGroupAskedByKeyBeforeLuminelStartsHasNoLightThere() {
        KeyedLightGroup<Object> sign = LuminelApi.owner("mymod").newKeyedGroup();
        assertEquals(LightState.NONE, sign.state("tube"), "no light is placed before Luminel starts");
        assertFalse(sign.inSight("tube"));
    }

    @Test
    @Order(6)
    void asLuminelStartsWhatWasCalledIsHandedOverMarksAndSettingsFirst() {
        luminel = TestLuminel.start().status(TestLuminel.Status.ownRenderer());
        assertEquals(List.of("marks full-bright true", "priority HIGH, lease 30, shadows false, smooth false",
            "add PointLight[7.0 8.0 9.0, #FFFFFF, intensity 1.0, reach 8.0]",
            "set 2 lights", "after lights"), luminel.calls());
        assertEquals(List.of(PointLight.at(13, 0, 0), PointLight.at(14, 0, 0)), luminel.lights(strip), "the last set");
        assertTrue(LuminelApi.drawing());
        assertTrue(drawing.calledThisFrame());
        assertFalse(stopped.calledThisFrame());
        strip.set(List.of());
        assertEquals("set 0 lights", lastCall(0));
        strip.flash(PointLight.at(0, 0, 0), 5);
        assertEquals("flash 5 " + PointLight.at(0, 0, 0), lastCall(0));
    }

    @Test
    @Order(7)
    void afterLuminelStartsLightsArePlacedOnTheClientsMainThreadOnly() throws InterruptedException {
        AtomicReference<Throwable> placing = new AtomicReference<>();
        AtomicReference<Boolean> reading = new AtomicReference<>();
        Thread other = new Thread(() -> readAndPlace(reading, placing));
        other.start();
        other.join();
        assertTrue(reading.get());
        assertTrue(placing.get() instanceof IllegalStateException);
        assertEquals("marks full-bright false", lastCall(0), "said on any thread");
        kept.remove();
        assertEquals("remove", lastCall(0));
    }

    /** Reads whether light is drawn, tries to place a light and says the mod marks nothing, as another thread would. */
    private static void readAndPlace(AtomicReference<Boolean> reading, AtomicReference<Throwable> placing) {
        reading.set(LuminelApi.drawing());
        placing.set(assertThrows(IllegalStateException.class, () -> kept.set(PointLight.at(0, 0, 0))));
        LuminelApi.owner("mymod").marksFullBright(false);
    }

    @Test
    @Order(8)
    void afterLuminelStartsGroupsAreMadeAndGivenSettingsOnAnyThreadUntilTheirFirstLight()
        throws InterruptedException {
        HandleLightGroup made = onAnotherThread(() -> LuminelApi.owner("late-mod").newHandleGroup()
            .priority(LightPriority.LOW));
        assertEquals("late-mod", made.owner().modId());
        made.add(PointLight.at(0, 0, 0));
        assertEquals("priority LOW", lastCall(1), "handed over with its first light");
        assertThrows(IllegalStateException.class, () -> onAnotherThread(() -> made.priority(LightPriority.HIGH)));
        made.priority(LightPriority.HIGH);
        assertEquals("priority HIGH", lastCall(0));
    }

    @Test
    @Order(9)
    void luminelStartsOnlyOnce() {
        assertThrows(IllegalStateException.class, () -> EngineSide.start(new PendingLights()));
    }

    /** The call the kit was handed that many calls before the last. */
    private static String lastCall(int before) {
        List<String> calls = luminel.calls();
        return calls.get(calls.size() - 1 - before);
    }

    /**
     * What {@code call} gives on a thread of its own, as a mod loading on another thread would call it; what it threw
     * there is thrown here.
     */
    private static <T> T onAnotherThread(Supplier<T> call) throws InterruptedException {
        AtomicReference<T> given = new AtomicReference<>();
        AtomicReference<RuntimeException> thrown = new AtomicReference<>();
        Thread other = new Thread(() -> callInto(call, given, thrown));
        other.start();
        other.join();
        if (thrown.get() != null) {
            throw thrown.get();
        }
        return given.get();
    }

    private static <T> void callInto(Supplier<T> call, AtomicReference<T> given,
        AtomicReference<RuntimeException> thrown) {
        try {
            given.set(call.get());
        } catch (RuntimeException failure) {
            thrown.set(failure);
        }
    }
}

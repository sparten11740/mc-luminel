package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.luminel.testkit.TestLuminel;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A group's settings once Luminel has started: given on any thread until its first light, or a keyed group's first
 * question by key, and handed over with it, only those given; clearing or renewing before then does nothing; after it,
 * refused off the main thread.
 */
@Tag("startsApi")
class SettingsBeforeFirstLightTest {
    /** A pose standing still, to follow. */
    private static final PoseSource STILL = (partialTick, localToWorld) -> true;

    /** The test kit the API is started with, reset before each test. */
    private TestLuminel luminel;

    @BeforeEach
    void startLuminel() {
        luminel = TestLuminel.start().status(TestLuminel.Status.ownRenderer());
    }

    @Test
    void settingsGivenOffTheMainThreadBeforeTheFirstLightAreHandedOverWithIt() throws InterruptedException {
        LightGroup lamp = offTheMainThread(() -> LuminelApi.owner("mymod").newGroup().priority(LightPriority.HIGH)
            .follow(STILL).lease(20).shadows(false).smooth(false));
        assertEquals(List.of(), luminel.calls(), "nothing handed before the first light");
        lamp.set(List.of(PointLight.at(1, 2, 3)));
        assertEquals(List.of("priority HIGH, follow " + STILL + ", lease 20, shadows false, smooth false",
            "set 1 lights"), luminel.calls(), "handed over as one");
        lamp.set(List.of(PointLight.at(1, 2, 3)));
        assertEquals("set 1 lights", lastCall(), "handed over once");
    }

    @Test
    void onlyTheSettingsGivenAreHandedOver() {
        HandleLightGroup lamp = LuminelApi.owner("mymod").newHandleGroup().lease(5);
        lamp.add(PointLight.at(0, 0, 0));
        assertEquals(List.of("lease 5", "add " + PointLight.at(0, 0, 0)), luminel.calls());
    }

    @Test
    void clearingOrRenewingAGroupBeforeItsFirstLightDoesNothingOnAnyThread() throws InterruptedException {
        LightGroup copy = offTheMainThread(() -> LuminelApi.owner("mymod").newGroup().lease(20));
        offTheMainThread(() -> clearAndRenew(copy));
        assertEquals(List.of(), luminel.calls());
    }

    @Test
    void onceTheGroupHasHadALightItsSettingsAreTheMainThreadsAlone() throws InterruptedException {
        HandleLightGroup lamp = LuminelApi.owner("mymod").newHandleGroup();
        lamp.flash(PointLight.at(0, 0, 0), 2);
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        Thread other = new Thread(() -> settingLeaseCatching(lamp, thrown));
        other.start();
        other.join();
        assertInstanceOf(IllegalStateException.class, thrown.get());
        lamp.lease(5);
        assertEquals("lease 5", lastCall());
    }

    @Test
    void onceAKeyedGroupHasBeenAskedByKeyItsSettingsAreTheMainThreadsAlone() throws InterruptedException {
        KeyedLightGroup<String> lamps = LuminelApi.owner("mymod").<String>newKeyedGroup().lease(20);
        assertEquals(LightState.NONE, lamps.state("a"), "an empty group asked by key");
        assertEquals("lease 20", lastCall(), "which hands its settings over, as a first light would");
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        Thread other = new Thread(() -> settingShadowsCatching(lamps, thrown));
        other.start();
        other.join();
        assertInstanceOf(IllegalStateException.class, thrown.get());
        lamps.shadows(false);
        assertEquals("shadows false", lastCall());
    }

    /** The last call the kit was handed. */
    private String lastCall() {
        List<String> calls = luminel.calls();
        return calls.get(calls.size() - 1);
    }

    /** Clears and renews a group, as a block entity's copy on the integrated server might as it is removed. */
    private static LightGroup clearAndRenew(LightGroup group) {
        group.clear();
        group.renew();
        return group;
    }

    /** What making something gives, made on a thread other than the main one. */
    private static <T> T offTheMainThread(java.util.function.Supplier<T> making) throws InterruptedException {
        AtomicReference<T> made = new AtomicReference<>();
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        Thread other = new Thread(() -> makeCatching(making, made, thrown));
        other.start();
        other.join();
        assertNull(thrown.get(), "refused off the main thread");
        return made.get();
    }

    private static <T> void makeCatching(java.util.function.Supplier<T> making, AtomicReference<T> made,
        AtomicReference<Throwable> thrown) {
        try {
            made.set(making.get());
        } catch (RuntimeException e) {
            thrown.set(e);
        }
    }

    private static void settingShadowsCatching(KeyedLightGroup<String> lamps, AtomicReference<Throwable> thrown) {
        try {
            lamps.shadows(false);
        } catch (RuntimeException e) {
            thrown.set(e);
        }
    }

    private static void settingLeaseCatching(HandleLightGroup lamp, AtomicReference<Throwable> thrown) {
        try {
            lamp.lease(5);
        } catch (RuntimeException e) {
            thrown.set(e);
        }
    }
}

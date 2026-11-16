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
 * A group's settings once Luminel has started: given on any thread until the group's first light is placed, as a field
 * holding {@code owner.group().lease(20)} in an object made off the client's main thread gives them, and handed to
 * Luminel with that light, those given and no others, clearing or renewing it before then doing nothing; from then on
 * refused off the main thread, as its lights are.
 */
@Tag("startsApi")
class SettingsBeforeFirstLightTest {
    /** A pose standing still, to follow. */
    private static final PoseSource STILL = (partialTick, localToWorld) -> true;

    /** The test kit the API is started with, reset before each test. */
    private TestLuminel luminel;

    @BeforeEach
    void startLuminel() {
        luminel = TestLuminel.start();
    }

    @Test
    void settingsGivenOffTheMainThreadBeforeTheFirstLightAreHandedOverWithIt() throws InterruptedException {
        LightGroup lamp = offTheMainThread(() -> LuminelApi.owner("mymod").group().priority(LightPriority.HIGH)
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
        LightGroup lamp = LuminelApi.owner("mymod").group().lease(5);
        lamp.add(PointLight.at(0, 0, 0));
        assertEquals(List.of("lease 5", "add " + PointLight.at(0, 0, 0)), luminel.calls());
    }

    @Test
    void clearingOrRenewingAGroupBeforeItsFirstLightDoesNothingOnAnyThread() throws InterruptedException {
        LightGroup copy = offTheMainThread(() -> LuminelApi.owner("mymod").group().lease(20));
        offTheMainThread(() -> clearAndRenew(copy));
        assertEquals(List.of(), luminel.calls());
    }

    @Test
    void onceTheGroupHasHadALightItsSettingsAreTheMainThreadsAlone() throws InterruptedException {
        LightGroup lamp = LuminelApi.owner("mymod").group();
        lamp.flash(PointLight.at(0, 0, 0), 2);
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        Thread other = new Thread(() -> settingLeaseCatching(lamp, thrown));
        other.start();
        other.join();
        assertInstanceOf(IllegalStateException.class, thrown.get());
        lamp.lease(5);
        assertEquals("lease 5", lastCall());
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

    private static void settingLeaseCatching(LightGroup lamp, AtomicReference<Throwable> thrown) {
        try {
            lamp.lease(5);
        } catch (RuntimeException e) {
            thrown.set(e);
        }
    }
}

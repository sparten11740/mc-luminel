package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.testkit.TestLuminel;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Groups kept for keys: the same group for the same key by identity while it lives, never by equals and never across
 * owners, looked up without making one; a key let go has its group cleared by a later call of any of the three, a
 * forgotten one at once; another level's group cleared for a new one; a lease given every tick renews it, keeping the
 * other settings; any thread may ask, but only the client's main thread clears a lit group.
 */
@Tag("startsApi")
class KeyedGroupTest {
    /** The consumer's lease, renewed every tick, in client ticks. */
    private static final int LEASE_TICKS = 10;
    /** How often a test asks the garbage collector to let a key go, and how long it waits each time, in ms. */
    private static final int MOST_COLLECTIONS = 50;
    private static final long COLLECTION_WAIT_MS = 10;
    private static final PointLight LAMP = PointLight.at(0.5, 64.5, 0.5);

    private final LightOwner owner = LuminelApi.owner("keyed-mod");
    private final Object level = new Object();
    private TestLuminel luminel;

    @BeforeEach
    void startLuminelInALevel() {
        luminel = TestLuminel.start();
        luminel.enterLevel(level);
    }

    @Test
    void aKeyHasTheSameGroupWhileItLives() {
        Object key = new Object();
        LightGroup group = owner.groupFor(key, level);
        assertSame(group, owner.groupFor(key, level));
        assertNotSame(group, owner.groupFor(new Object(), level), "another key, another group");
        group.set(List.of(LAMP));
        assertEquals(List.of(LAMP), luminel.lights(owner.groupFor(key, level)));
    }

    @Test
    void keysAreToldApartByIdentityNeverByEquals() {
        List<String> key = new ArrayList<>();
        List<String> equal = new ArrayList<>();
        LightGroup group = owner.groupFor(key, level);
        assertEquals(key, equal);
        assertNotSame(group, owner.groupFor(equal, level), "equal keys are two keys");
        key.add("its hash changed");
        assertSame(group, owner.groupFor(key, level), "found though its own hash changed");
    }

    @Test
    void twoOwnersNeverShareAGroupForOneKey() {
        Object key = new Object();
        assertNotSame(owner.groupFor(key, level), LuminelApi.owner("other-keyed-mod").groupFor(key, level));
    }

    @Test
    void aKeyLetGoHasItsGroupClearedByALaterGroupFor() throws InterruptedException {
        assertClearedOnceCollected(asking -> owner.groupFor(asking, level));
    }

    @Test
    void aKeyLetGoHasItsGroupClearedByALaterLookUp() throws InterruptedException {
        assertClearedOnceCollected(owner::keptGroup);
    }

    @Test
    void aKeyLetGoHasItsGroupClearedByALaterForget() throws InterruptedException {
        assertClearedOnceCollected(owner::forget);
    }

    /** Lights a group for a key let go, then has the collector take it while that call asks after another key. */
    private void assertClearedOnceCollected(Consumer<Object> call) throws InterruptedException {
        LightGroup group = litForKeyLetGo();
        assertEquals(List.of(LAMP), luminel.lights(group));
        Object asking = new Object();
        for (int tries = 0; tries < MOST_COLLECTIONS && !luminel.lights(group).isEmpty(); tries++) {
            System.gc();
            Thread.sleep(COLLECTION_WAIT_MS);
            call.accept(asking);
        }
        assertEquals(List.of(), luminel.lights(group), "cleared once its key was collected");
    }

    /** A lit group for a key nothing holds once this returns. */
    private LightGroup litForKeyLetGo() {
        LightGroup group = owner.groupFor(new Object(), level);
        group.set(List.of(LAMP));
        return group;
    }

    @Test
    void aLookUpGivesTheKeysGroupAndNeverMakesOne() throws InterruptedException {
        Object key = new Object();
        assertNull(owner.keptGroup(key), "none before groupFor");
        assertNull(owner.keptGroup(key), "nor made by asking");
        LightGroup group = owner.groupFor(key, level);
        assertSame(group, owner.keptGroup(key));
        assertSame(group, onAnotherThread(() -> owner.keptGroup(key)), "any thread may ask");
        assertNull(owner.keptGroup(new Object()), "another key has none");
        owner.groupFor(new ArrayList<String>(), level);
        assertNull(owner.keptGroup(new ArrayList<String>()), "nor has an equal one");
        owner.forget(key);
        assertNull(owner.keptGroup(key), "none once forgotten");
        assertNull(owner.keptGroup(key), "and none made since");
    }

    @Test
    void aForgottenKeysLightsGoAtOnceAndItsNextGroupIsNew() {
        Object key = new Object();
        LightGroup group = owner.groupFor(key, level).lease(LEASE_TICKS);
        group.set(List.of(LAMP));
        owner.forget(key);
        assertEquals(List.of(), luminel.lights(group), "gone at once, not after the lease");
        assertNotSame(group, owner.groupFor(key, level));
        owner.forget(key);
        owner.forget(new Object());
    }

    @Test
    void anotherLevelClearsTheKeysGroupAndMakesOneForIt() {
        Object key = new Object();
        LightGroup inFirst = owner.groupFor(key, level);
        inFirst.set(List.of(LAMP));
        Object next = new Object();
        LightGroup inNext = owner.groupFor(key, next);
        assertNotSame(inFirst, inNext);
        assertEquals(List.of(), luminel.lights(inFirst), "the first level's group cleared");
        assertSame(inNext, owner.groupFor(key, next));
        luminel.enterLevel(next);
        inNext.set(List.of(LAMP));
        assertEquals(List.of(LAMP), luminel.lights(inNext), "lit in its own level");
        assertNotSame(inNext, owner.groupFor(key, level), "not handed back for the level left");
    }

    @Test
    void aLeaseGivenEveryTickRenewsItAndKeepsTheOtherSettings() {
        Object key = new Object();
        owner.groupFor(key, level).shadows(false).priority(LightPriority.HIGH);
        for (int tick = 0; tick < 2 * LEASE_TICKS; tick++) {
            owner.groupFor(key, level).lease(LEASE_TICKS).set(List.of(LAMP));
            luminel.tick();
        }
        LightGroup group = owner.groupFor(key, level);
        assertEquals(new TestLuminel.Settings(LightPriority.HIGH, null, LEASE_TICKS, false, true),
            luminel.settings(group), "the lease as given, the others kept");
        owner.groupFor(key, level).lease(LEASE_TICKS).lease(LEASE_TICKS);
        luminel.tick(LEASE_TICKS - 1);
        assertEquals(List.of(LAMP), luminel.lights(group), "renewed, never stacked");
        luminel.tick();
        assertEquals(List.of(), luminel.lights(group), "gone once a whole lease passed unrenewed");
    }

    @Test
    void anyThreadMayAskButOnlyTheClientsMainThreadClearsALitGroup() throws InterruptedException {
        Object key = new Object();
        LightGroup group = owner.groupFor(key, level);
        assertSame(group, onAnotherThread(() -> owner.groupFor(key, level)));
        Object fresh = new Object();
        LightGroup made = onAnotherThread(() -> owner.groupFor(fresh, level).lease(LEASE_TICKS));
        assertSame(made, owner.groupFor(fresh, level), "made off the main thread, kept for the key");
        group.set(List.of(LAMP));
        assertTrue(onAnotherThread(() -> thrown(() -> owner.forget(key))) instanceof IllegalStateException);
        assertTrue(onAnotherThread(() -> thrown(() -> owner.groupFor(key, new Object())))
            instanceof IllegalStateException);
        assertSame(group, owner.groupFor(key, level), "kept, as neither call could clear it");
        assertEquals(List.of(LAMP), luminel.lights(group));
    }

    @Test
    void aKeyAndALevelAreNeeded() {
        assertThrows(NullPointerException.class, () -> owner.groupFor(null, level));
        assertThrows(NullPointerException.class, () -> owner.groupFor(new Object(), null));
        assertThrows(NullPointerException.class, () -> owner.forget(null));
    }

    /** What that gives on a thread of its own, which the test waits for. */
    private static <T> T onAnotherThread(Supplier<T> asked) throws InterruptedException {
        AtomicReference<T> answer = new AtomicReference<>();
        Thread other = new Thread(() -> answer.set(asked.get()));
        other.start();
        other.join();
        return answer.get();
    }

    /** What that throws, or null. */
    private static Throwable thrown(Runnable call) {
        try {
            call.run();
            return null;
        } catch (RuntimeException failure) {
            return failure;
        }
    }
}

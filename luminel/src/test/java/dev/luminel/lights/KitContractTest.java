package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.Light;
import dev.luminel.api.LightEngine;
import dev.luminel.api.LightEngine.GroupSettings;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightKey;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightPriority;
import dev.luminel.api.LightState;
import dev.luminel.api.LightStatus;
import dev.luminel.api.LitDrawing;
import dev.luminel.api.LitFrame;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.PoseSource;
import dev.luminel.api.SegmentLight;
import dev.luminel.testkit.KitEngines;
import dev.luminel.testkit.TestLuminel;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The test kit keeps lights as the registry it stands in for does: one script played through the API against both,
 * compared after each step and tick, leaves every group, handle and flash the same in both.
 */
@Tag("startsApi")
class KitContractTest {
    private static final Both BOTH = new Both();
    /** How far the frames' game draws the world, in blocks, and the lights its backend takes. */
    private static final double VIEW_DISTANCE = 64;
    private static final int MAX_LIGHTS = 256;
    /** The leases the script gives, first and later, and its flash's length, in client ticks. */
    private static final int LEASE_TICKS = 3;
    private static final int LATER_LEASE_TICKS = 5;
    private static final int FLASH_TICKS = 2;
    /** The ticks a light takes to fade in whole, and more than a light taken away by key waits under it. */
    private static final int FADE_TICKS = 3;
    private static final int PAST_WAIT_TICKS = 5;

    private final LightOwner owner = LuminelApi.owner("contract-mod");
    /** The script's groups and the handles it was given, compared after each step. */
    private final List<LightGroup> groups = new ArrayList<>();
    private final List<LightHandle> handles = new ArrayList<>();
    /** The keys the script gives, whose lights and continuation are compared in each keyed group after each step. */
    private final List<Object> keys = List.of("a", "b", "c", "d");
    private LightRegistry registry;
    private TestLuminel kit;
    /** The level the client is in, as the registry reads it; the kit is told of each change. */
    private Object clientLevel;

    @BeforeAll
    static void startTheApiWithBoth() {
        LuminelApi.start(BOTH);
    }

    @BeforeEach
    void freshEngines() {
        clientLevel = null;
        registry = new LightRegistry(Ships.NONE, () -> 0, () -> clientLevel);
        kit = KitEngines.apart();
        BOTH.registry = registry;
        BOTH.kit = KitEngines.engineOf(kit);
    }

    @Test
    void oneScriptLeavesBothTheSameLightsHandlesAndSettings() {
        LightGroup lamps = compared(owner.group().lease(LEASE_TICKS).priority(LightPriority.HIGH).shadows(false));
        LightGroup strip = compared(owner.group());
        LightGroup sparks = compared(owner.group().smooth(false));
        compared(owner.group().priority(LightPriority.LOW));
        handles.add(lamps.add(light(1)));
        handles.add(lamps.add(light(2)));
        handles.add(lamps.add(light(3)));
        strip.set(lights(10, 4));
        sparks.flash(light(20), FLASH_TICKS);
        frameAndCompare("placed");
        handles.get(1).set(light(4));
        handles.get(0).remove();
        strip.set(lights(10, 2));
        strip.set(lights(30, 5));
        frameAndCompare("changed");
        tickAndCompare(FLASH_TICKS, "the flash run out");
        lamps.renew();
        tickAndCompare(LEASE_TICKS, "the lease run out after a renewal");
        handles.add(lamps.add(light(5)));
        handles.add(lamps.add(light(6)));
        lamps.set(List.of(light(7)));
        frameAndCompare("set over handles");
        PoseSource still = (partialTick, localToWorld) -> true;
        strip.follow(still);
        sparks.shadows(true).smooth(true);
        lamps.lease(LATER_LEASE_TICKS);
        frameAndCompare("settings given");
        owner.clear();
        frameAndCompare("owner cleared");
        strip.set(lights(40, 3));
        handles.add(sparks.add(light(8)));
        frameAndCompare("lit again");
        registry.leaveLevel();
        kit.reset();
        frameAndCompare("level left");
        strip.set(lights(50, 2));
        handles.add(lamps.add(light(9)));
        tickAndCompare(LATER_LEASE_TICKS, "lit after leaving, the later lease run out");
    }

    @Test
    void aGroupMadeForALevelPlacesLightsInItAloneInBoth() {
        Object first = new Object();
        LightGroup early = compared(owner.group(first));
        early.set(lights(5, 1));
        frameAndCompare("made between levels: nothing placed yet");
        enter(first);
        early.set(lights(5, 1));
        LightGroup inFirst = compared(owner.group(first));
        LightGroup anywhere = compared(owner.group());
        LightGroup inOther = compared(owner.group(new Object()));
        SegmentLight run = SegmentLight.between(0, 0, 0, 4, 0, 0);
        inFirst.set(List.of(run.colors(0xFF0000, 0x0000FF), light(1)));
        handles.add(inFirst.add(light(2)));
        anywhere.set(List.of(run.colors(0x00FF00, 0xFFFF00)));
        inOther.set(lights(10, 2));
        handles.add(inOther.add(light(12)));
        frameAndCompare("placed in the first level");
        leave();
        inFirst.set(lights(20, 2));
        handles.add(inFirst.add(light(22)));
        inFirst.flash(light(23), FLASH_TICKS);
        anywhere.set(lights(30, 1));
        frameAndCompare("the first level left: its group places nothing, the other again");
        enter(first);
        inFirst.set(lights(40, 1));
        frameAndCompare("back in the same object, the group stays left");
    }

    @Test
    void groupsKeptForKeysRenewForgetAndChangeLevelAlikeInBoth() {
        Object first = new Object();
        enter(first);
        Object lamp = new Object();
        Object panel = new Object();
        LightGroup lampGroup = compared(owner.groupFor(lamp, first).priority(LightPriority.HIGH));
        compared(owner.groupFor(panel, first));
        for (int tick = 0; tick < 2 * LATER_LEASE_TICKS; tick++) {
            owner.groupFor(lamp, first).lease(LATER_LEASE_TICKS).set(lights(1, 1));
            owner.groupFor(panel, first).lease(LATER_LEASE_TICKS).set(lights(5, 2));
            tickAndCompare(1, "a lease given every tick, renewed");
        }
        assertSame(lampGroup, owner.groupFor(lamp, first));
        owner.forget(lamp);
        frameAndCompare("a key forgotten, its lights gone at once");
        Object next = new Object();
        LightGroup inNext = compared(owner.groupFor(panel, next));
        frameAndCompare("asked with another level, the key's group cleared");
        leave();
        enter(next);
        inNext.set(lights(10, 1));
        frameAndCompare("the new group lit in its level");
    }

    @Test
    void lightsKeptByKeyPassBetweenGroupsSharingKeysAlikeInBoth() {
        LightGroup left = compared(owner.group().shareKeys(true));
        LightGroup right = compared(owner.group().shareKeys(true));
        LightGroup apart = compared(owner.group());
        LightGroup shadowless = compared(owner.group().shareKeys(true).shadows(false));
        left.set(Map.of("a", light(1), "b", light(2), "c", light(3)));
        right.set(Map.of("d", light(4)));
        apart.set(Map.of("a", light(5)));
        tickAndCompare(FADE_TICKS, "lit by key");
        left.set(Map.of("a", light(1), "c", light(3)));
        right.set(Map.of("d", light(4), "b", light(6)));
        frameAndCompare("b passed from left to right in a tick, moved");
        left.set(Map.of("c", light(3), "a", light(7)));
        apart.set(Map.of());
        frameAndCompare("left's keys given again, a moved; apart's a left out, waiting apart");
        right.set(Map.of("d", light(4), "b", light(6), "a", light(8)));
        frameAndCompare("a set where left holds it and apart's waits apart, lit anew");
        tickAndCompare(FADE_TICKS, "faded in");
        left.clear();
        right.set(Map.of("d", light(4)));
        shadowless.set(Map.of("c", light(3)));
        frameAndCompare("left cleared and right's a and b left out, c set where shadows differ, lit anew");
        tickAndCompare(1, "waiting a tick");
        left.set(Map.of("a", light(1), "b", light(2)));
        frameAndCompare("a and b continued by left a tick later");
        tickAndCompare(PAST_WAIT_TICKS, "the rest's wait run out");
        right.set(Map.of("d", light(4), "c", light(9)));
        left.set(List.of(light(10)));
        frameAndCompare("c lit anew past the wait; left given a list, its lights by key taken away first");
        right.set(Map.of("d", light(4), "c", light(9), "a", light(1)));
        left.set(Map.of("b", light(2)));
        frameAndCompare("a and b continued once more, left's list taken away");
        LightGroup leased = compared(owner.group().shareKeys(true).lease(LATER_LEASE_TICKS));
        leased.set(Map.of("a", light(11)));
        right.set(Map.of("d", light(4), "c", light(9)));
        tickAndCompare(LATER_LEASE_TICKS, "the lease run out, a waiting");
        right.set(Map.of("d", light(4), "c", light(9), "a", light(12)));
        frameAndCompare("the leased group's a continued by right");
        right.set(Map.of("d", light(4), "c", light(9)));
        registry.leaveLevel();
        kit.reset();
        right.set(Map.of("a", light(12)));
        frameAndCompare("the level left, nothing waits");
    }

    @Test
    void lightsKeptByPlacePassBetweenGroupsFollowingPosesOnlyUnderTheSamePoseInBoth() {
        PoseSource pose = (partialTick, localToWorld) -> true;
        LightGroup first = compared(owner.group().shareKeys(true).follow(pose));
        LightGroup same = compared(owner.group().shareKeys(true).follow(pose));
        LightGroup other = compared(owner.group().shareKeys(true).follow((partialTick, localToWorld) -> true));
        LightGroup unposed = compared(owner.group().shareKeys(true));
        first.setByPlace(List.of(light(1), light(2)));
        tickAndCompare(FADE_TICKS, "lit by place under a pose");
        first.setByPlace(List.of());
        other.setByPlace(List.of(light(1)));
        unposed.set(Map.of("a", light(3)));
        frameAndCompare("1 set by place under another pose, lit anew");
        assertFalse(BOTH.continued(other, LightKey.at(light(1))));
        same.setByPlace(List.of(light(1), light(2)));
        frameAndCompare("1 and 2 continued under the same pose");
        assertTrue(BOTH.continued(same, LightKey.at(light(2))));
    }

    /** Has the client enter that level, for both. */
    private void enter(Object level) {
        clientLevel = level;
        kit.enterLevel(level);
    }

    /** Has the client leave its level, for both, as Luminel sees it leave. */
    private void leave() {
        clientLevel = null;
        registry.leaveLevel();
        kit.leaveLevel();
    }

    @Test
    void bothLetGoOfADrawingAfterTheLightsThatThrowsOrIsRemovedAndDropTheQuadsOfOneThatThrows() {
        registry.publish(LightStatus.none().backend("depth").drawing(true).afterLights(true));
        LitDrawing throwing = LuminelApi.drawAfterLights(KitContractTest::squareThenMistake);
        LitDrawing removed = LuminelApi.drawAfterLights(frame -> { });
        LitDrawing kept = LuminelApi.drawAfterLights(frame -> square(frame, 5));
        removed.remove();
        LitFrame frame = new LitFrame(new Matrix4f(), 0, 0, 0, 0F);
        LitFrame kitFrame = new LitFrame(new Matrix4f(), 0, 0, 0, 0F);
        registry.announce(frame);
        assertThrows(IllegalStateException.class, () -> kit.callAfterLights(kitFrame));
        assertFalse(throwing.called());
        assertFalse(removed.called());
        assertTrue(kept.called());
        assertEquals(1, frame.beforeTranslucents().size(), "the kept drawing's square alone");
        assertEquals(frame.beforeTranslucents().corners(), kitFrame.beforeTranslucents().corners());
    }

    @Test
    void bothLetGoOfADrawingAfterTheLightsThatThrowsACheckedException() {
        registry.publish(LightStatus.none().backend("depth").drawing(true).afterLights(true));
        LitDrawing throwing = LuminelApi.drawAfterLights(frame -> {
            throw CheckedMistake.thrown();
        });
        LitDrawing kept = LuminelApi.drawAfterLights(frame -> square(frame, 5));
        LitFrame frame = new LitFrame(new Matrix4f(), 0, 0, 0, 0F);
        LitFrame kitFrame = new LitFrame(new Matrix4f(), 0, 0, 0, 0F);
        registry.announce(frame);
        assertThrows(IOException.class, () -> kit.callAfterLights(kitFrame));
        assertFalse(throwing.called());
        assertTrue(kept.called());
        assertEquals(frame.beforeTranslucents().corners(), kitFrame.beforeTranslucents().corners());
    }

    /** A square, then a mod's mistake. */
    private static void squareThenMistake(LitFrame frame) {
        square(frame, 1);
        throw new IllegalStateException("a mod's mistake");
    }

    /** A white square a block wide, that many blocks east. */
    private static void square(LitFrame frame, double east) {
        frame.beforeTranslucents().corner(east, 0, 0, 0xFFFFFFFF);
        frame.beforeTranslucents().corner(east, 0, 1, 0xFFFFFFFF);
        frame.beforeTranslucents().corner(east + 1, 0, 1, 0xFFFFFFFF);
        frame.beforeTranslucents().corner(east + 1, 0, 0, 0xFFFFFFFF);
    }

    /** A group the script plays, compared after each step. */
    private LightGroup compared(LightGroup group) {
        groups.add(group);
        return group;
    }

    /** A frame drawn, every light shown, then both compared. */
    private void frameAndCompare(String when) {
        registry.frame(new Viewpoint(0, 0, 0, 0F, VIEW_DISTANCE, Sight.EVERYTHING), MAX_LIGHTS, LightKind.all());
        registry.noteShown(light -> true);
        for (int at = 0; at < groups.size(); at++) {
            LightGroup group = groups.get(at);
            Group record = registry.recordOf(group);
            String which = when + ", group " + at;
            assertEquals(kit.lights(group), record == null ? List.of() : lightsOf(record.lights), which);
            assertEquals(kit.flashes(group), record == null ? List.of() : lightsOf(record.flashes), which);
            assertEquals(kit.settings(group), settingsOf(record == null ? new Group(owner, 0) : record), which);
            assertEquals(kit.keyedLights(group), record == null ? Map.of() : keyedLightsOf(record), which);
            for (Object key : keys) {
                BOTH.continued(group, key);
            }
        }
        for (LightHandle handle : handles) {
            assertEquals(BOTH.kit.removed(handle), registry.removed(handle), when);
            assertEquals(BOTH.kit.light(handle), registry.light(handle), when);
        }
    }

    /** That many client ticks of both, each followed by a frame and compared. */
    private void tickAndCompare(int ticks, String when) {
        for (int tick = 1; tick <= ticks; tick++) {
            registry.tick();
            kit.tick();
            frameAndCompare(when + ", tick " + tick);
        }
    }

    private static List<Light> lightsOf(List<PlacedLight> placed) {
        return placed.stream().map(PlacedLight::light).toList();
    }

    private static Map<Object, Light> keyedLightsOf(Group record) {
        Map<Object, Light> keyed = new HashMap<>();
        record.byKey.forEach((key, placed) -> keyed.put(key, placed.light()));
        return keyed;
    }

    private static TestLuminel.Settings settingsOf(Group record) {
        return new TestLuminel.Settings(record.priority, record.givenPose(), record.leaseTicks(), record.shadows,
            record.smooth, record.sharesKeys);
    }

    private static Light light(int x) {
        return PointLight.at(x, 0, 0);
    }

    /** That many lights in a row along x from {@code x}. */
    private static List<Light> lights(int x, int count) {
        return IntStream.range(x, x + count).mapToObj(KitContractTest::light).toList();
    }

    /**
     * The engine the API starts with here: every call goes to both, answered by the registry, but whether a group has
     * lights and whether a drawing after the lights is still called, which both must say alike.
     */
    private static final class Both implements LightEngine {
        LightRegistry registry;
        LightEngine kit;

        @Override
        public void add(LightGroup group, LightHandle handle, Light light) {
            registry.add(group, handle, light);
            kit.add(group, handle, light);
        }

        @Override
        public void set(LightHandle handle, Light light) {
            registry.set(handle, light);
            kit.set(handle, light);
        }

        @Override
        public void set(LightGroup group, List<? extends Light> lights) {
            registry.set(group, lights);
            kit.set(group, lights);
        }

        @Override
        public void set(LightGroup group, Map<?, ? extends Light> lights) {
            registry.set(group, lights);
            kit.set(group, lights);
        }

        @Override
        public void flash(LightGroup group, Light light, int ticks) {
            registry.flash(group, light, ticks);
            kit.flash(group, light, ticks);
        }

        @Override
        public Light light(LightHandle handle) {
            return registry.light(handle);
        }

        @Override
        public void remove(LightHandle handle) {
            registry.remove(handle);
            kit.remove(handle);
        }

        @Override
        public float shown(LightHandle handle) {
            return registry.shown(handle);
        }

        @Override
        public float shown(LightGroup group, int index) {
            return registry.shown(group, index);
        }

        @Override
        public float shownFor(LightGroup group, Object key) {
            return registry.shownFor(group, key);
        }

        /** Whether the registry's group continued the key's light, which the kit's must say alike. */
        @Override
        public boolean continued(LightGroup group, Object key) {
            boolean continued = registry.continued(group, key);
            assertEquals(continued, kit.continued(group, key), "whether the group continued the key's light");
            return continued;
        }

        @Override
        public LightState whyFor(LightGroup group, Object key) {
            return registry.whyFor(group, key);
        }

        @Override
        public boolean removed(LightHandle handle) {
            return registry.removed(handle);
        }

        @Override
        public void clear(LightGroup group) {
            registry.clear(group);
            kit.clear(group);
        }

        @Override
        public void clear(LightOwner owner) {
            registry.clear(owner);
            kit.clear(owner);
        }

        @Override
        public boolean hasLights(LightGroup group) {
            boolean has = registry.hasLights(group);
            assertEquals(has, kit.hasLights(group), "whether the group has lights");
            return has;
        }

        @Override
        public void renew(LightGroup group) {
            registry.renew(group);
            kit.renew(group);
        }

        @Override
        public void settings(LightGroup group, GroupSettings given) {
            registry.settings(group, given);
            kit.settings(group, given);
        }

        @Override
        public LightStatus status() {
            return registry.status();
        }

        @Override
        public Object level() {
            Object level = registry.level();
            assertSame(level, kit.level(), "the client's level");
            return level;
        }

        @Override
        public void afterLights(Consumer<LitFrame> drawing) {
            registry.afterLights(drawing);
            kit.afterLights(drawing);
        }

        @Override
        public boolean callsAfterLights(Consumer<LitFrame> drawing) {
            boolean calls = registry.callsAfterLights(drawing);
            assertEquals(calls, kit.callsAfterLights(drawing), "whether the drawing is still called");
            return calls;
        }

        @Override
        public void stopAfterLights(Consumer<LitFrame> drawing) {
            registry.stopAfterLights(drawing);
            kit.stopAfterLights(drawing);
        }
    }
}

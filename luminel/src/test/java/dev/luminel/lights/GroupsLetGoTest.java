package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.HandleLightGroup;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.PoseSource;
import java.lang.ref.WeakReference;
import org.joml.Matrix4d;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Groups the mod lets go are let go by the registry too, though the pose a group follows holds the group, once cleared
 * by the mod, its lease or leaving the level; a group the mod keeps follows its pose again once lit after a clear; and
 * a kept group whose lease ran out or whose level was left lets go of its key, though its pose holds the key.
 */
class GroupsLetGoTest {
    /** How many times the collector is asked to run before a group still there counts as held. */
    private static final int COLLECTIONS = 20;
    /** How long to wait between the collector's runs, in milliseconds, for it to finish its work. */
    private static final long BETWEEN_COLLECTIONS_MS = 10;
    /** A lease of a tick, run out by the next. */
    private static final int LEASE = 1;

    private LightRegistry registry;
    private LightOwner owner;

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        owner = LuminelApi.owner("mymod");
    }

    @Test
    void aGroupClearedByItsModIsLetGoOnceTheModLetsGoOfIt() throws InterruptedException {
        assertTrue(collected(lampClearedByItsMod()), "the registry kept the lamp's group, held by its pose");
    }

    @Test
    void aGroupWhoseLeaseRanOutIsLetGoOnceTheModLetsGoOfIt() throws InterruptedException {
        assertTrue(collected(lampPastItsLease()), "the registry kept the lamp's group, held by its pose");
    }

    @Test
    void theGroupsOfALevelLeftAreLetGoOnceTheModLetsGoOfThem() throws InterruptedException {
        assertTrue(collected(lampInALevelLeft()), "the registry kept the lamp's group, held by its pose");
    }

    @Test
    void aKeptGroupWhoseLeaseRanOutLetsGoOfItsKey() throws InterruptedException {
        TestEngine.enterLevel("overworld");
        assertTrue(collected(keyPastItsLease()), "the owner kept the group, its pose holding the key");
    }

    @Test
    void aKeptGroupOfALevelLeftLetsGoOfItsKey() throws InterruptedException {
        TestEngine.enterLevel("overworld");
        WeakReference<Object> key = keyInALevelLeft();
        assertTrue(collected(key), "the owner kept the group, its pose holding the key");
    }

    @Test
    void aGroupKeptFollowsItsPoseAgainOnceLitAfterAClear() throws InterruptedException {
        HandleLightGroup lamps = owner.newHandleGroup().follow(new TenBlocksEast());
        lamps.add(PointLight.at(1, 0, 0));
        lamps.clear();
        collected(new WeakReference<>(new Object()));
        lamps.add(PointLight.at(1, 0, 0));
        assertEquals(11, TestEngine.frame(registry, 8, 0F).get(0).x1());
    }

    /** A lamp's group, drawn, then cleared by the lamp's mod, which lets go of the lamp: weakly. */
    private WeakReference<HandleLightGroup> lampClearedByItsMod() {
        Lamp lamp = new Lamp(owner);
        TestEngine.frame(registry, 8, 0F);
        lamp.light.clear();
        return new WeakReference<>(lamp.light);
    }

    /** A lamp's group, drawn till its lease ran out, the lamp let go by its mod: weakly. */
    private WeakReference<HandleLightGroup> lampPastItsLease() {
        Lamp lamp = new Lamp(owner);
        lamp.light.lease(LEASE);
        TestEngine.tickAndFrame(registry, 8);
        assertEquals(0, registry.count(), "the lease ran out");
        return new WeakReference<>(lamp.light);
    }

    /** A lamp's group, drawn in a level the player then left, the lamp let go by its mod: weakly. */
    private WeakReference<HandleLightGroup> lampInALevelLeft() {
        Lamp lamp = new Lamp(owner);
        TestEngine.frame(registry, 8, 0F);
        registry.leaveLevel();
        return new WeakReference<>(lamp.light);
    }

    /** A block entity's key, its kept group lit with a pose holding it till its lease ran out, then let go: weakly. */
    private WeakReference<Object> keyPastItsLease() {
        Object block = new Object();
        owner.groupFor(block, "overworld").lease(LEASE).follow(new HeldBy(block)).set(PointLight.at(0, 1, 0));
        TestEngine.tickAndFrame(registry, 8);
        assertEquals(0, registry.count(), "the lease ran out");
        return new WeakReference<>(block);
    }

    /** A block entity's key, its kept group lit with a pose holding it in a level the player then left: weakly. */
    private WeakReference<Object> keyInALevelLeft() {
        Object block = new Object();
        owner.groupFor(block, "overworld").follow(new HeldBy(block)).set(PointLight.at(0, 1, 0));
        TestEngine.frame(registry, 8, 0F);
        TestEngine.enterLevel("nether");
        registry.leaveLevel();
        return new WeakReference<>(block);
    }

    /** Runs the collector until the referent is gone or {@link #COLLECTIONS} runs pass; whether it went. */
    private static boolean collected(WeakReference<?> reference) throws InterruptedException {
        for (int run = 0; run < COLLECTIONS && reference.get() != null; run++) {
            System.gc();
            Thread.sleep(BETWEEN_COLLECTIONS_MS);
        }
        return reference.get() == null;
    }

    /** A pose holding the block entity it shows, as a renderer's lambda capturing it would. */
    private record HeldBy(Object block) implements PoseSource {
        @Override
        public boolean pose(float partialTick, Matrix4d localToWorld) {
            return block != null;
        }
    }

    /** A block entity's stand-in, with a light: it holds its group, and is the pose the group follows. */
    private static final class Lamp implements PoseSource {
        final HandleLightGroup light;

        Lamp(LightOwner owner) {
            light = owner.newHandleGroup().follow(this);
            light.add(PointLight.at(0, 1, 0));
        }

        @Override
        public boolean pose(float partialTick, Matrix4d localToWorld) {
            return true;
        }
    }

    /** A pose ten blocks east of the world's origin, held by nothing but the group following it. */
    private static final class TenBlocksEast implements PoseSource {
        @Override
        public boolean pose(float partialTick, Matrix4d localToWorld) {
            localToWorld.translation(10, 0, 0);
            return true;
        }
    }
}

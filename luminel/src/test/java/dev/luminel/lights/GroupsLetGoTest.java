package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.PoseSource;
import java.lang.ref.WeakReference;
import org.joml.Matrix4d;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Groups the mod lets go are let go by the registry too, though the pose a group follows holds the group, as a pose
 * following a block entity holds the block entity and so its group: once cleared, by the mod, its lease or the level
 * being left. A group the mod keeps follows its pose again once lit after a clear, though nothing but the group holds
 * the pose.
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
    void aGroupKeptFollowsItsPoseAgainOnceLitAfterAClear() throws InterruptedException {
        LightGroup lamps = owner.group().follow(new TenBlocksEast());
        lamps.add(PointLight.at(1, 0, 0));
        lamps.clear();
        collected(new WeakReference<>(new Object()));
        lamps.add(PointLight.at(1, 0, 0));
        assertEquals(11, TestEngine.frame(registry, 8, 0F).get(0).x1());
    }

    /** A lamp's group, drawn, then cleared by the lamp's mod, which lets go of the lamp: weakly. */
    private WeakReference<LightGroup> lampClearedByItsMod() {
        Lamp lamp = new Lamp(owner);
        TestEngine.frame(registry, 8, 0F);
        lamp.light.clear();
        return new WeakReference<>(lamp.light);
    }

    /** A lamp's group, drawn till its lease ran out, the lamp let go by its mod: weakly. */
    private WeakReference<LightGroup> lampPastItsLease() {
        Lamp lamp = new Lamp(owner);
        lamp.light.lease(LEASE);
        TestEngine.tickAndFrame(registry, 8);
        assertEquals(0, registry.count(), "the lease ran out");
        return new WeakReference<>(lamp.light);
    }

    /** A lamp's group, drawn in a level the player then left, the lamp let go by its mod: weakly. */
    private WeakReference<LightGroup> lampInALevelLeft() {
        Lamp lamp = new Lamp(owner);
        TestEngine.frame(registry, 8, 0F);
        registry.leaveLevel();
        return new WeakReference<>(lamp.light);
    }

    /** Asks the collector to run until what the reference refers to is gone, or it has run so many times; whether. */
    private static boolean collected(WeakReference<?> reference) throws InterruptedException {
        for (int run = 0; run < COLLECTIONS && reference.get() != null; run++) {
            System.gc();
            Thread.sleep(BETWEEN_COLLECTIONS_MS);
        }
        return reference.get() == null;
    }

    /** A block entity's stand-in, with a light: it holds its group, and is the pose the group follows. */
    private static final class Lamp implements PoseSource {
        final LightGroup light;

        Lamp(LightOwner owner) {
            light = owner.group().follow(this);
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

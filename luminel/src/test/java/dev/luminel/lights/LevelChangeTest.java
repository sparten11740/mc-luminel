package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.HandleLightGroup;
import dev.luminel.api.KeyedLightGroup;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.client.LevelSeen;
import dev.luminel.render.MovingLights;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * A level left as a frame of the next is drawn before its first tick, as after a portal: the frame leaves it once, so
 * a light placed in that frame outlasts the tick, and moving things' lights are placed again in the next level.
 */
class LevelChangeTest {
    private static final PointLight LAMP = PointLight.at(2, 64, 0).color(0xFFB866).reach(8);

    @Test
    void theFirstFrameInTheNextLevelLeavesTheLastAndWhatItPlacesOutlastsTheTick() {
        LightRegistry registry = TestEngine.freshRegistry();
        LevelSeen<String> seen = new LevelSeen<>();
        HandleLightGroup mod = LuminelApi.owner("mymod").newHandleGroup();
        MovingLights<String> moving = new MovingLights<>((thing, offset) -> (partialTick, pose) -> {
            pose.translation(offset[0], 64 + offset[1], offset[2]);
            return true;
        });
        assertFalse(seen.left("overworld"), "a tick in the first level");
        mod.add(LAMP);
        held(moving);
        assertEquals(2, registry.count());

        assertTrue(seen.left("nether"), "a frame in the next level, before its first tick");
        moving.clear();
        registry.leaveLevel();
        assertEquals(0, registry.count());
        mod.add(LAMP);
        held(moving);
        assertFalse(seen.left("nether"), "the next level's first tick, which leaves nothing");
        assertEquals(2, registry.count());
        assertEquals(2, TestEngine.frame(registry, 16, 0F).size());

        assertTrue(seen.left(null), "the title screen");
        assertFalse(seen.left("overworld"), "a level joined from the title screen, none left");
    }

    @Test
    void updatingAnOldHandleBeforeCleanupCannotMoveItToTheNewLevel() {
        LightRegistry registry = TestEngine.freshRegistry();
        TestEngine.enterLevel("overworld");
        LightHandle old = LuminelApi.owner("mymod").newHandleGroup("overworld").add(LAMP);
        TestEngine.enterLevel("nether");
        old.set(LAMP.movedTo(5, 64, 0));
        registry.leaveLevel();
        assertTrue(old.removed());
        assertEquals(0, registry.count());
    }

    @Test
    void whatTheNextLevelGivesBeforeLuminelSeesTheLastLeftOutlastsTheLeaving() {
        LightRegistry registry = TestEngine.freshRegistry();
        TestEngine.enterLevel("overworld");
        HandleLightGroup lamps = LuminelApi.owner("mymod").newHandleGroup();
        LightGroup torches = LuminelApi.owner("other").newGroup();
        HandleLightGroup left = LuminelApi.owner("third").newHandleGroup();
        LightHandle lampLeft = lamps.add(LAMP);
        torches.set(List.of(LAMP));
        left.add(LAMP);
        left.flash(LAMP, 10);

        TestEngine.enterLevel("nether");
        LightHandle lampLoaded = lamps.add(LAMP.movedTo(5, 64, 0));
        torches.set(List.of(LAMP.movedTo(6, 64, 0)));
        lamps.flash(LAMP, 10);
        registry.leaveLevel();
        assertTrue(lampLeft.removed(), "given in the level left");
        assertFalse(lampLoaded.removed(), "given in the next level, before Luminel's tick saw the last left");
        assertEquals(3, registry.count(), "the lamp, the torch set again and the flash, given in the next level");
        Group record = registry.recordOf(left);
        assertTrue(record == null || record.lights.isEmpty(), "a group given only in the level left");

        TestEngine.enterLevel(null);
        registry.leaveLevel();
        assertEquals(0, registry.count(), "leaving for the title screen takes every light away");
    }

    @Test
    void aKeyedLightGivenInTheLevelLeftLeavesNoKeyBehindInAGroupGivenMoreInTheNext() {
        LightRegistry registry = TestEngine.freshRegistry();
        TestEngine.enterLevel("overworld");
        KeyedLightGroup<Object> keyed = LuminelApi.owner("mymod").newKeyedGroup();
        keyed.set(Map.of("lamp", LAMP));
        TestEngine.enterLevel("nether");
        keyed.flash(LAMP, 10);
        registry.leaveLevel();
        assertEquals(1, registry.count(), "the flash given in the next level");
        keyed.set(Map.of("lamp", LAMP.movedTo(5, 64, 0)));
        assertEquals(2, registry.count(), "the lamp given again under its key, placed anew");
        assertFalse(keyed.continued("lamp"), "nothing of the level left continues");
    }

    /** The player holding a torch, as the lights of things that move find it each tick. */
    private static void held(MovingLights<String> moving) {
        moving.begin();
        moving.offer("player", LAMP.movedTo(0, 0, 0), 0, 1, 0, 1);
        moving.place();
    }
}

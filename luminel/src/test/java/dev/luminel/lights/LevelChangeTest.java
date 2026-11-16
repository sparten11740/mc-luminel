package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.client.LevelSeen;
import dev.luminel.render.MovingLights;
import org.junit.jupiter.api.Test;

/**
 * A level left as a frame of the next is drawn before its first tick, as after a portal: the frame leaves it, once, so
 * a mod's light placed in that frame outlasts the tick, and the lights of things that move, let go as the level is
 * left, are placed again in the next.
 */
class LevelChangeTest {
    private static final PointLight LAMP = PointLight.at(2, 64, 0).colour(0xFFB866).reach(8);

    @Test
    void theFirstFrameInTheNextLevelLeavesTheLastAndWhatItPlacesOutlastsTheTick() {
        LightRegistry registry = TestEngine.freshRegistry();
        LevelSeen<String> seen = new LevelSeen<>();
        LightGroup mod = LuminelApi.owner("mymod").group();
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

    /** The player holding a torch, as the lights of things that move find it each tick. */
    private static void held(MovingLights<String> moving) {
        moving.begin();
        moving.offer("player", LAMP.movedTo(0, 0, 0), 0, 1, 0, 1);
        moving.place();
    }
}

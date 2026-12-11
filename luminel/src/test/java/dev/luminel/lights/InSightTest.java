package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.BlockBox;
import dev.luminel.api.KeyedLightGroup;
import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightState;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Whether a group's light was in sight in the last frame, by index or by key: the box round its reach, and its stand-in
 * box's, against the camera's view, as the ranking weighs it, and false for a light that frame didn't weigh, however it
 * last stood, for one that waited under its key through it, or for an index or key without one.
 */
class InSightTest {
    private static final int ROOMY = 64;
    /** A camera at the origin seeing only what lies east of it. */
    private static final Sight EAST = (minX, minY, minZ, maxX, maxY, maxZ) -> maxX > 0;

    private final LightRegistry registry = TestEngine.freshRegistry();
    private final LightOwner owner = LuminelApi.owner("sight-mod");
    private final KeyedLightGroup<Object> group = owner.newKeyedGroup();
    private final Map<Object, Light> lights = new HashMap<>();

    @Test
    void aLightIsInSightWhereTheBoxRoundItsReachIs() {
        place("ahead", PointLight.at(10, 0, 0).reach(4));
        place("behind", PointLight.at(-10, 0, 0).reach(4));
        place("lighting what is ahead", PointLight.at(-3, 0, 0).reach(8));
        frame(ROOMY, EAST);
        assertTrue(group.inSight("ahead"));
        assertFalse(group.inSight("behind"));
        assertTrue(group.inSight("lighting what is ahead"), "behind the camera, its reach in view");
        frame(ROOMY, Sight.EVERYTHING);
        assertTrue(group.inSight("behind"), "a frame with no view to test sees everything");
    }

    @Test
    void aLightStandingInIsInSightWhereTheBoxRoundItsStandInBoxsReachIs() {
        PointLight behind = PointLight.at(-10.5, 0.5, 0.5).reach(4).standsIn(true);
        place("boxed", behind.standInBox(BlockBox.of(-11, 0, 0, -1, 0, 0)));
        place("unboxed", behind);
        frame(ROOMY, EAST);
        assertTrue(group.inSight("boxed"), "its box reaching up to the camera, and its reach past it");
        assertFalse(group.inSight("unboxed"));
    }

    @Test
    void ofTwoLightsPastTheCapOnlyTheOneInSightTookAPlaceFromAnother() {
        place("near, behind", PointLight.at(-2, 0, 0).reach(1));
        place("far, ahead", PointLight.at(30, 0, 0).reach(4));
        frame(1, EAST);
        assertEquals(LightState.DRAWN, group.state("far, ahead"), "in sight, so ranked first");
        assertEquals(LightState.PAST_CAP, group.state("near, behind"));
        assertFalse(group.inSight("near, behind"));
        assertTrue(group.inSight("far, ahead"));
    }

    @Test
    void aLightTheLastFrameDidNotWeighIsNotInSightHoweverItStoodBefore() {
        place("lamp", PointLight.at(10, 0, 0).reach(4));
        assertFalse(group.inSight("lamp"), "new");
        frame(ROOMY, EAST);
        assertTrue(group.inSight("lamp"));
        place("lamp", PointLight.at(500, 0, 0).reach(4));
        frame(ROOMY, EAST);
        assertFalse(group.inSight("lamp"), "beyond the view distance plus its reach");
        place("lamp", PointLight.at(10, 0, 0).reach(4));
        frame(ROOMY, EAST);
        assertTrue(group.inSight("lamp"), "back");
        frame(0, EAST);
        assertFalse(group.inSight("lamp"), "nothing draws");
        assertFalse(group.inSight("never given"));
    }

    @Test
    void aLightTakenAfterAFrameItWaitedThroughIsNotInSightUntilTheNextFrame() {
        KeyedLightGroup<Object> from = owner.newKeyedGroup().shareKeys(true);
        KeyedLightGroup<Object> to = owner.newKeyedGroup().shareKeys(true);
        Light lamp = PointLight.at(10, 0, 0).reach(4);
        from.set(Map.of("lamp", lamp));
        for (int tick = 0; tick < 4; tick++) {
            frame(ROOMY, EAST);
        }
        from.set(Map.of());
        frame(ROOMY, EAST);
        to.set(Map.of("lamp", lamp));
        assertFalse(to.inSight("lamp"), "waiting under its key in the last frame");
        frame(ROOMY, EAST);
        assertTrue(to.inSight("lamp"), "continued, then weighed");
    }

    @Test
    void aLightByIndexIsNotInSightWhileNewThenWhereTheBoxRoundItsReachIs() {
        LightGroup listed = owner.newGroup();
        listed.set(List.of(PointLight.at(10, 0, 0).reach(4), PointLight.at(-10, 0, 0).reach(4)));
        assertFalse(listed.inSight(0), "new");
        frame(ROOMY, EAST);
        assertTrue(listed.inSight(0));
        assertFalse(listed.inSight(1), "behind");
        assertFalse(listed.inSight(2), "past the list's end");
        assertFalse(listed.inSight(-1));
    }

    /** Gives the group that light for that key beside the others given. */
    private void place(Object key, Light light) {
        lights.put(key, light);
        group.set(lights);
    }

    /** A client tick, then a frame for a backend taking that many lights, seen from the origin with that sight. */
    private void frame(int maxLights, Sight sight) {
        registry.tick(true);
        TestEngine.frame(registry, maxLights, 0F, sight);
    }
}

package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.testkit.TestLuminel;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Whether a group's light was in sight, by index or by key, as the API asks it: not in a level the client left, a null
 * key refused, and the test kit answering what a test stages, else by the light's state, and false where the group has
 * no light.
 */
@Tag("startsApi")
class InSightApiTest {
    private static final PointLight LAMP = PointLight.at(0.5, 64.5, 0.5);

    private TestLuminel luminel;

    @BeforeEach
    void start() {
        luminel = TestLuminel.start().status(TestLuminel.Status.ownRenderer());
    }

    @Test
    void aGroupWhoseLevelTheClientLeftHasNothingInSightByIndex() {
        Object level = new Object();
        luminel.enterLevel(level);
        LightGroup group = LuminelApi.owner("mymod").newGroup(level);
        group.set(List.of(LAMP));
        luminel.frame();
        assertTrue(group.inSight(0));
        luminel.enterLevel(new Object());
        assertFalse(group.inSight(0));
    }

    @Test
    void aGroupWhoseLevelTheClientLeftHasNothingInSightByKey() {
        Object level = new Object();
        luminel.enterLevel(level);
        KeyedLightGroup<Object> group = LuminelApi.owner("mymod").newKeyedGroup(level);
        group.set(LightKey.byPlace(List.of(LAMP)));
        luminel.frame();
        assertTrue(group.inSight(LightKey.at(LAMP)));
        luminel.enterLevel(new Object());
        assertFalse(group.inSight(LightKey.at(LAMP)));
    }

    @Test
    void theKitAnswersByIndexWhatATestStagesElseByTheState() {
        LightGroup group = LuminelApi.owner("mymod").newGroup();
        group.set(List.of(LAMP, LAMP.reach(4)));
        assertFalse(group.inSight(1), "new until a frame");
        luminel.frame();
        assertTrue(group.inSight(1), "drawn, so weighed");
        luminel.state(group, 0, LightState.PAST_CAP);
        assertTrue(group.inSight(0), "past the cap, weighed, so in sight unless staged");
        luminel.inSight(group, 0, false);
        assertFalse(group.inSight(0));
        luminel.visibility(group, 1, 0F);
        assertFalse(group.inSight(1), "new, not weighed yet");
        assertFalse(group.inSight(2), "no light at the index");
        assertThrows(IllegalArgumentException.class, () -> luminel.inSight(group, 2, true));
    }

    @Test
    void theKitAnswersByKeyWhatATestStagesElseByTheState() {
        KeyedLightGroup<Object> group = LuminelApi.owner("mymod").newKeyedGroup();
        group.set(Map.of("lamp", LAMP, "other", LAMP.reach(4)));
        luminel.state(group, "lamp", LightState.PAST_CAP);
        assertTrue(group.inSight("lamp"), "past the cap, weighed, so in sight unless staged");
        luminel.inSight(group, "lamp", false);
        assertFalse(group.inSight("lamp"));
        luminel.visibility(group, "other", 0F);
        assertFalse(group.inSight("other"), "new, not weighed yet");
        assertFalse(group.inSight("never given"));
        assertThrows(NullPointerException.class, () -> group.inSight(null));
    }
}

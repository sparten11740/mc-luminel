package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.luminel.testkit.TestLuminel;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * How a group's light fared, by index or by key, as the API asks it: another level answered by the group itself, a null
 * key refused, and the test kit answering what a test stages, else by the light's fade and the status, and none where
 * the group has no light.
 */
@Tag("startsApi")
class StateApiTest {
    private static final PointLight LAMP = PointLight.at(0.5, 64.5, 0.5);

    private TestLuminel luminel;

    @BeforeEach
    void start() {
        luminel = TestLuminel.start().status(TestLuminel.Status.ownRenderer());
    }

    @Test
    void takingAndReturningTheSameLightRestartsOneWait() {
        KeyedLightGroup<Object> group = LuminelApi.owner("mymod").newKeyedGroup();
        group.set(Map.of("lamp", LAMP));
        group.clear();
        group.set(Map.of("lamp", LAMP));
        group.clear();
        luminel.tick(2);
        assertEquals(LightState.WAITING_UNDER_KEY, group.state("lamp"));
        luminel.tick();
        assertEquals(LightState.NONE, group.state("lamp"));
    }

    @Test
    void aGroupWhoseLevelTheClientLeftSaysSoByIndex() {
        Object level = new Object();
        luminel.enterLevel(level);
        LightGroup group = LuminelApi.owner("mymod").newGroup(level);
        group.set(List.of(LAMP));
        luminel.frame();
        assertEquals(LightState.DRAWN, group.state(0));
        luminel.enterLevel(new Object());
        assertEquals(LightState.OTHER_LEVEL, group.state(0));
    }

    @Test
    void aGroupWhoseLevelTheClientLeftSaysSoByKey() {
        Object level = new Object();
        luminel.enterLevel(level);
        KeyedLightGroup<Object> group = LuminelApi.owner("mymod").newKeyedGroup(level);
        group.set(LightKey.byPlace(List.of(LAMP)));
        luminel.frame();
        assertEquals(LightState.DRAWN, group.state(LightKey.at(LAMP)));
        luminel.enterLevel(new Object());
        assertEquals(LightState.OTHER_LEVEL, group.state(LightKey.at(LAMP)));
    }

    @Test
    void theKitAnswersByIndexWhatATestStagesElseByTheFadeAndStatus() {
        LightGroup group = LuminelApi.owner("mymod").newGroup();
        group.set(List.of(LAMP, LAMP.reach(4)));
        assertEquals(LightState.NEW, group.state(1), "until a frame");
        luminel.frame();
        assertEquals(LightState.DRAWN, group.state(1), "shown whole from the frame on");
        luminel.state(group, 0, LightState.WAITING_FOR_SHADOW);
        assertEquals(LightState.WAITING_FOR_SHADOW, group.state(0));
        luminel.visibility(group, 1, 0F);
        assertEquals(LightState.NEW, group.state(1));
        luminel.status(TestLuminel.Status.none());
        assertEquals(LightState.NOT_DRAWABLE, group.state(1));
        assertEquals(LightState.NONE, group.state(2), "no light at the index");
        assertThrows(IllegalArgumentException.class, () -> luminel.state(group, 2, LightState.DRAWN));
    }

    @Test
    void theKitAnswersByKeyWhatATestStagesElseByTheFadeAndStatus() {
        KeyedLightGroup<Object> group = LuminelApi.owner("mymod").newKeyedGroup();
        group.set(Map.of("lamp", LAMP));
        luminel.state(group, "lamp", LightState.WAITING_FOR_SHADOW);
        assertEquals(LightState.WAITING_FOR_SHADOW, group.state("lamp"));
        group.set(Map.of("other", LAMP));
        luminel.visibility(group, "other", 0F);
        assertEquals(LightState.NEW, group.state("other"));
        luminel.status(TestLuminel.Status.none());
        assertEquals(LightState.NOT_DRAWABLE, group.state("other"));
        assertEquals(LightState.WAITING_UNDER_KEY, group.state("lamp"), "let go, for its own next set");
        luminel.tick(3);
        assertEquals(LightState.NONE, group.state("lamp"), "waiting no longer");
        assertThrows(NullPointerException.class, () -> group.state(null));
    }
}

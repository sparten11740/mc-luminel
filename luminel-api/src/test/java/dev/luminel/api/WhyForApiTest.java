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
 * How a group's light fared, as the API asks it: another level answered by the group itself, a null key refused, and
 * the test kit answering what a test stages, else by the light's fade and the status.
 */
@Tag("startsApi")
class WhyForApiTest {
    private static final PointLight LAMP = PointLight.at(0.5, 64.5, 0.5);

    private TestLuminel luminel;

    @BeforeEach
    void start() {
        luminel = TestLuminel.start();
    }

    @Test
    void aGroupWhoseLevelTheClientLeftSaysSo() {
        Object level = new Object();
        luminel.enterLevel(level);
        LightGroup group = LuminelApi.owner("mymod").group(level);
        group.setByPlace(List.of(LAMP));
        assertEquals(LightState.DRAWN, group.whyFor(LightKey.at(LAMP)));
        luminel.enterLevel(new Object());
        assertEquals(LightState.OTHER_LEVEL, group.whyFor(LightKey.at(LAMP)));
    }

    @Test
    void theKitAnswersWhatATestStagesElseByTheFadeAndStatus() {
        LightGroup group = LuminelApi.owner("mymod").group();
        group.set(Map.of("lamp", LAMP));
        luminel.whyFor(group, "lamp", LightState.WAITING_FOR_SHADOW);
        assertEquals(LightState.WAITING_FOR_SHADOW, group.whyFor("lamp"));
        group.set(Map.of("other", LAMP));
        luminel.shownFor(group, "other", 0F);
        assertEquals(LightState.NEW, group.whyFor("other"));
        luminel.status(LightStatus.none());
        assertEquals(LightState.NOT_DRAWABLE, group.whyFor("other"));
        assertEquals(LightState.WAITING_UNDER_KEY, group.whyFor("lamp"), "let go, for its own next set");
        luminel.tick(3);
        assertEquals(LightState.NONE, group.whyFor("lamp"), "waiting no longer");
        assertThrows(NullPointerException.class, () -> group.whyFor(null));
    }
}

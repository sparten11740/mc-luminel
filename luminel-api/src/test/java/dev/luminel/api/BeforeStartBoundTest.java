package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.testkit.TestLuminel;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The bound on what the API keeps before Luminel starts: past it a light's handle comes back removed, and a group's
 * set adds no more; only what was kept is handed over as Luminel starts.
 */
@Tag("startsApi")
class BeforeStartBoundTest {
    @Test
    void pastTheBoundLightsAreLetGoAndOnlyWhatWasKeptIsHandedOver() {
        HandleLightGroup many = LuminelApi.owner("mymod").newHandleGroup();
        List<LightHandle> kept = new ArrayList<>();
        for (int light = 0; light < PendingLights.MOST_KEPT; light++) {
            kept.add(many.add(PointLight.at(light, 0, 0)));
        }
        assertTrue(kept.stream().noneMatch(LightHandle::removed));
        LightHandle past = many.add(PointLight.at(-1, 0, 0));
        assertTrue(past.removed());
        assertNull(past.light());
        kept.get(0).remove();
        LightGroup strip = LuminelApi.owner("mymod").newGroup();
        strip.set(List.of(PointLight.at(-2, 0, 0), PointLight.at(-3, 0, 0)));
        TestLuminel luminel = TestLuminel.start();
        List<String> handed = luminel.calls();
        assertEquals(PendingLights.MOST_KEPT, handed.size());
        assertEquals("set 1 lights", handed.get(handed.size() - 1));
        assertEquals(List.of(PointLight.at(-2, 0, 0)), luminel.lights(strip), "the first that fit");
    }
}

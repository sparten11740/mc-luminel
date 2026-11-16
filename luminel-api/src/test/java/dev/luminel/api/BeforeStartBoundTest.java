package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The bound on what the API keeps before Luminel starts, as on a server, where it never does: up to the bound every
 * light placed is kept, past it a light is let go, its handle coming back removed, as are the positions a group's
 * lights given at once add past it; what was kept, no more, is handed over as Luminel starts.
 */
@Tag("startsApi")
class BeforeStartBoundTest {
    @Test
    void pastTheBoundLightsAreLetGoAndOnlyWhatWasKeptIsHandedOver() {
        LightGroup many = LuminelApi.owner("mymod").group();
        List<LightHandle> kept = new ArrayList<>();
        for (int light = 0; light < PendingLights.MOST_KEPT; light++) {
            kept.add(many.add(PointLight.at(light, 0, 0)));
        }
        assertTrue(kept.stream().noneMatch(LightHandle::removed));
        LightHandle past = many.add(PointLight.at(-1, 0, 0));
        assertTrue(past.removed());
        assertNull(past.light());
        kept.get(0).remove();
        LightGroup strip = LuminelApi.owner("mymod").group();
        strip.set(List.of(PointLight.at(-2, 0, 0), PointLight.at(-3, 0, 0)));
        RecordingEngine engine = new RecordingEngine();
        LuminelApi.start(engine);
        assertEquals(PendingLights.MOST_KEPT, engine.handed.size());
        assertTrue(engine.handed.contains("add " + PointLight.at(-2, 0, 0)));
        assertFalse(engine.handed.contains("add " + PointLight.at(-3, 0, 0)));
    }
}

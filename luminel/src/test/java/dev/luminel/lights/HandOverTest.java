package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightPriority;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.SegmentLight;
import dev.luminel.backend.DrawnLight;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Lights placed before Luminel starts, as a mod whose start-up runs first places them: once Luminel starts its
 * registry they are drawn as they were last set, with their group's settings, shadows and smoothing among them, and the
 * ones removed meanwhile are not.
 */
@Tag("startsApi")
class HandOverTest {
    @Test
    void lightsPlacedBeforeLuminelStartsAreDrawnOnceItHas() {
        LightGroup panel = LuminelApi.owner("mymod").group().priority(LightPriority.HIGH).lease(2).shadows(false)
            .smooth(false);
        LightHandle strip = panel.add(SegmentLight.between(1, 0, 0, 2, 0, 0));
        strip.set(SegmentLight.between(3, 0, 0, 4, 0, 0));
        LightHandle gone = panel.add(SegmentLight.between(5, 0, 0, 6, 0, 0));
        gone.remove();
        LightRegistry registry = new LightRegistry(Ships.NONE, TestEngine::timer);
        LuminelApi.start(registry);
        List<? extends DrawnLight> drawn = TestEngine.frame(registry, 8, 0F);
        assertEquals(1, drawn.size());
        assertEquals(3, drawn.get(0).x1());
        assertFalse(drawn.get(0).shadows(), "the group's shadows handed over");
        assertEquals(1, registry.count());
        strip.set(SegmentLight.between(3, 0, 0, 4, 0, 0).colour(0x0000FF));
        assertEquals(0x0000FF, TestEngine.frame(registry, 8, 0F).get(0).colour(), "the group's smoothing handed over");
        registry.tick();
        registry.tick();
        assertTrue(strip.removed(), "the lease handed over runs out");
    }
}

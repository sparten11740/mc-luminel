package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.HandleLightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightPriority;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.SegmentLight;
import dev.luminel.api.engine.EngineSide;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Lights placed before Luminel starts are drawn once it has, as last set, with their group's settings; those removed
 * meanwhile are not.
 */
@Tag("startsApi")
class HandOverTest {
    @Test
    void lightsPlacedBeforeLuminelStartsAreDrawnOnceItHas() {
        HandleLightGroup panel = LuminelApi.owner("mymod").newHandleGroup().priority(LightPriority.HIGH).lease(2)
            .shadows(false).smooth(false);
        LightHandle strip = panel.add(SegmentLight.between(1, 0, 0, 2, 0, 0));
        strip.set(SegmentLight.between(3, 0, 0, 4, 0, 0));
        LightHandle gone = panel.add(SegmentLight.between(5, 0, 0, 6, 0, 0));
        gone.remove();
        LightRegistry registry = new LightRegistry(Ships.NONE, TestEngine::timer, TestEngine::clientLevel);
        EngineSide.start(registry);
        List<? extends DrawnLight> drawn = TestEngine.frame(registry, 8, 0F);
        assertEquals(1, drawn.size());
        assertEquals(3, drawn.get(0).x1());
        assertFalse(drawn.get(0).shadows(), "the group's shadows handed over");
        assertEquals(1, registry.count());
        strip.set(SegmentLight.between(3, 0, 0, 4, 0, 0).color(0x0000FF));
        assertEquals(0x0000FF, TestEngine.frame(registry, 8, 0F).get(0).color(), "the group's smoothing handed over");
        registry.tick(true);
        registry.tick(true);
        assertTrue(strip.removed(), "the lease handed over runs out");
    }
}

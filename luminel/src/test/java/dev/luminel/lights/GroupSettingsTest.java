package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.HandleLightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightPriority;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A group's settings as the registry takes them, a value a call: a setting given once the group has lights leaves
 * those given before as they were.
 */
class GroupSettingsTest {
    private LightRegistry registry;

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
    }

    @Test
    void aSettingGivenLeavesThoseGivenBefore() {
        HandleLightGroup panel = LuminelApi.owner("mymod").newHandleGroup().shadows(false);
        LightHandle strip = panel.add(PointLight.at(1, 2, 3));
        panel.lease(2);
        panel.priority(LightPriority.HIGH);
        assertFalse(TestEngine.frame(registry, 8, 0F).get(0).shadows(), "the shadows given before");
        registry.tick(true);
        assertFalse(strip.removed());
        registry.tick(true);
        assertTrue(strip.removed(), "the lease given after runs out");
    }
}

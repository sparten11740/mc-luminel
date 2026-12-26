package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.SpotLight;
import org.junit.jupiter.api.Test;

/**
 * How far a spot light given a reach past other lights' is drawn: as far as asked, or as its cone lets it, while the
 * backend draws the shadows it needs and its group has them on, else as far as any other light.
 */
class SpotReachTest {
    private static final int ROOMY = 64;
    private static final float ABOUT = 0.5F;
    private static final SpotLight NARROW = SpotLight.at(0, 0, 5).cone(10, 28).reach(96);

    private final LightRegistry registry = TestEngine.freshRegistry();
    private final LightGroup group = LuminelApi.owner("far-mod").newGroup();

    @Test
    void itReachesAsFarAsItsConeLetsIt() {
        registry.drawsFar(true);
        assertEquals(96, drawn(NARROW));
        assertEquals(50, drawn(NARROW.reach(50)));
        assertEquals(96, drawn(NARROW.cone(10, 32)));
        assertEquals(77.7F, drawn(NARROW.cone(10, 42)), ABOUT);
        assertEquals(64.4F, drawn(NARROW.cone(10, 55)), ABOUT);
        assertEquals(54, drawn(NARROW.cone(10, 90)), ABOUT);
    }

    @Test
    void withoutItsShadowsItReachesAsFarAsAnyOther() {
        registry.drawsFar(false);
        assertEquals(32, drawn(NARROW));
        registry.drawsFar(true);
        group.shadows(false);
        assertEquals(32, drawn(NARROW));
        assertEquals(20, drawn(NARROW.reach(20)));
    }

    private float drawn(SpotLight light) {
        group.set(light);
        return TestEngine.tickAndFrame(registry, ROOMY).get(0).reach();
    }
}

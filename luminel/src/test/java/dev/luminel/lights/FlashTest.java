package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.backend.DrawnLight;
import java.util.List;
import org.joml.Matrix4d;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Flashes, lights lit for a moment with no handle: drawn at full strength from the first frame, they stay their ticks
 * from the first frame drawing them, even when the backend held them back first, then fade out over three and go;
 * they hold no position among the group's lights, move with its pose, and go with it when it is cleared; one of no
 * ticks is refused.
 */
class FlashTest {
    /** How close two fades must be to count as the same. */
    private static final float CLOSE = 1e-5F;

    private LightRegistry registry;
    private LightGroup sparks;

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        sparks = LuminelApi.owner("mymod").group();
    }

    @Test
    void aFlashIsDrawnAtFullStrengthFromTheFirstFrame() {
        sparks.flash(PointLight.at(1, 0, 0), 2);
        assertEquals(1F, TestEngine.frame(registry, 8, 0F).get(0).fade(), CLOSE);
    }

    @Test
    void aFlashStaysItsTicksThenFadesOutOverThreeAndGoes() {
        sparks.flash(PointLight.at(1, 0, 0), 2);
        assertEquals(1F, TestEngine.frame(registry, 8, 0.5F).get(0).fade(), CLOSE);
        registry.tick();
        assertEquals(1F, TestEngine.frame(registry, 8, 0.5F).get(0).fade(), CLOSE, "a tick in");
        registry.tick();
        assertEquals(1F, TestEngine.frame(registry, 8, 0.4F).get(0).fade(), CLOSE, "1.9 ticks in");
        assertEquals(1, registry.count());
        assertEquals(1F - 0.1F / 3, TestEngine.frame(registry, 8, 0.5F).get(0).fade(), CLOSE, "its two ticks up");
        assertEquals(0, registry.count());
        for (int tick = 0; tick < 3; tick++) {
            registry.tick();
        }
        assertEquals(List.of(), TestEngine.frame(registry, 8, 0.5F), "faded out over three ticks");
    }

    @Test
    void aFlashHeldBackForItsShadowStaysItsTicksFromTheFirstFrameDrawingIt() {
        sparks.flash(PointLight.at(1, 0, 0), 2);
        for (int tick = 0; tick < 4; tick++) {
            heldBackFrame();
            registry.tick();
        }
        assertEquals(1, registry.count(), "held back longer than its ticks, it waits");
        TestEngine.frame(registry, 8, 0F);
        registry.tick();
        assertEquals(1F, TestEngine.frame(registry, 8, 0.9F).get(0).fade(), CLOSE, "1.9 ticks after it was drawn");
        assertEquals(1, registry.count());
        registry.tick();
        TestEngine.frame(registry, 8, 0F);
        assertEquals(0, registry.count(), "its two ticks up");
    }

    @Test
    void aFlashHeldBackForASecondStartsItsTimeAllTheSame() {
        sparks.flash(PointLight.at(1, 0, 0), 2);
        for (int tick = 0; tick < PlacedLight.MOST_FLASH_WAIT_TICKS + 3; tick++) {
            heldBackFrame();
            registry.tick();
        }
        heldBackFrame();
        assertEquals(0, registry.count());
    }

    @Test
    void aFlashHoldsNoPositionAmongTheGroupsLights() {
        sparks.set(List.of(PointLight.at(1, 0, 0), PointLight.at(2, 0, 0)));
        sparks.flash(PointLight.at(3, 0, 0), 10);
        sparks.set(List.of(PointLight.at(1, 0, 0)));
        assertEquals(2, registry.count());
        assertEquals(List.of(1.0, 3.0), TestEngine.frame(registry, 8, 0F).stream().map(DrawnLight::x1).sorted()
            .toList());
    }

    @Test
    void aFlashMovesWithItsGroupsPose() {
        sparks.follow(FlashTest::tenBlocksEast).flash(PointLight.at(1, 0, 0), 5);
        assertEquals(11, TestEngine.frame(registry, 8, 0F).get(0).x1());
    }

    @Test
    void clearingTheGroupTakesItsFlashesAway() {
        sparks.flash(PointLight.at(1, 0, 0), 100);
        sparks.clear();
        assertEquals(0, registry.count());
    }

    @Test
    void aFlashOfNoTicksIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> sparks.flash(PointLight.at(1, 0, 0), 0));
        assertThrows(NullPointerException.class, () -> sparks.flash(null, 2));
    }

    /** A frame at the start of the tick whose backend holds every light back, as one waiting for shadow volumes. */
    private void heldBackFrame() {
        registry.frame(new Viewpoint(0, 0, 0, 0F, TestEngine.VIEW_DISTANCE, Sight.EVERYTHING), 8, LightKind.all());
        registry.noteShown(light -> false);
    }

    /** A pose ten blocks east of the world's origin. */
    private static boolean tenBlocksEast(float partialTick, Matrix4d localToWorld) {
        localToWorld.translation(10, 0, 0);
        return true;
    }
}

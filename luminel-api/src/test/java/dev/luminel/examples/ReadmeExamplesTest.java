package dev.luminel.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;
import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

/**
 * The README's Java examples, which mods copy: each is held verbatim in this package, outside the API's own, so it
 * compiles against the API's public types alone, and runs here: the lamp sets and clears its light before Luminel has
 * started, and the glow's pose puts the light where the entity is drawn between its ticks, hiding it once removed.
 */
class ReadmeExamplesTest {
    /** How close two coordinates must be to count as the same, in blocks. */
    private static final double CLOSE = 1e-9;

    @Test
    void everyJavaExampleInTheReadmeIsHeldHereVerbatim() throws IOException {
        List<String> examples = HeldExamples.in("luminel.readme");
        assertFalse(examples.isEmpty(), "the README has Java examples");
        assertEquals(List.of(), HeldExamples.notHeld(examples), "not held verbatim in dev.luminel.examples");
    }

    @Test
    void theLampSetsAndClearsItsLightBeforeLuminelStarts() {
        LampLight lamp = new LampLight();
        lamp.tick(1.5, 64.5, -3.5);
        lamp.removed();
        assertFalse(LampLight.drawing());
    }

    @Test
    void theGlowIsWhereTheEntityIsDrawnBetweenItsTicksAndHiddenOnceRemoved() {
        Entity entity = new Entity();
        entity.moveTo(10, 64, -20);
        entity.moveTo(12, 64, -16);
        EntityGlow glow = new EntityGlow(entity);
        glow.tick();
        Matrix4d localToWorld = new Matrix4d();
        assertTrue(glow.pose(0.25F, localToWorld));
        Vector3d light = localToWorld.transformPosition(new Vector3d(0, 1, 0));
        assertEquals(10.5, light.x, CLOSE);
        assertEquals(65, light.y, CLOSE);
        assertEquals(-19, light.z, CLOSE);
        entity.remove();
        assertFalse(glow.pose(0.5F, localToWorld.identity()));
        glow.removed();
    }
}

package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

/**
 * Sight through the game's frustum, asked of a box by its corners: it reaches the frustum's own test, making no box,
 * and answers as the frustum's public test of a box made for it does, boxes in sight, beside it and behind the camera
 * among them.
 */
class FrustumSightTest {
    /** How many boxes are asked, and how far from the camera their corners lie, in blocks. */
    private static final int BOXES = 10_000;
    private static final double SPREAD = 80;

    @Test
    void itAnswersAsTheFrustumsTestOfABoxMadeForIt() {
        Frustum frustum = new Frustum(new Matrix4f().rotateY(0.7F).rotateX(0.3F),
            new Matrix4f().perspective((float) Math.toRadians(70), 16F / 9F, 0.05F, 512F));
        frustum.prepare(100.5, 64.2, -200.7);
        FrustumSight sight = new FrustumSight(frustum);
        assertTrue(sight.direct(), "the frustum's own test of a box by its corners is found");
        Random random = new Random(42);
        int seen = 0;
        for (int box = 0; box < BOXES; box++) {
            double x = 100.5 + (random.nextDouble() - 0.5) * 2 * SPREAD;
            double y = 64.2 + (random.nextDouble() - 0.5) * 2 * SPREAD;
            double z = -200.7 + (random.nextDouble() - 0.5) * 2 * SPREAD;
            double size = random.nextDouble() * 16;
            boolean visible = frustum.isVisible(new AABB(x, y, z, x + size, y + size, z + size));
            assertEquals(visible, sight.sees(x, y, z, x + size, y + size, z + size), "the box at " + x + ", " + y
                + ", " + z + " of " + size);
            seen += visible ? 1 : 0;
        }
        assertTrue(seen > BOXES / 20 && seen < BOXES - BOXES / 20, "boxes in sight and out of it, " + seen + " seen");
    }
}

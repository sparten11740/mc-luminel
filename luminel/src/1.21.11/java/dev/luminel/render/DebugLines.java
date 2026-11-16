package dev.luminel.render;

import dev.luminel.lights.LightRegistry;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.phys.Vec3;

/** Draws the debug overlay's lines as the game's gizmos, which it gathers as the level's render state is extracted. */
public final class DebugLines {
    /** How wide the overlay's lines are drawn, as the gizmos measure it. */
    private static final float WIDTH = 2F;

    private DebugLines() {
    }

    /** Hands the game the overlay's lines for this frame while it is on; called where the frame's gizmos gather. */
    public static void draw(DebugOverlay overlay, LightRegistry registry) {
        if (overlay.on()) {
            overlay.draw(registry, DebugLines::line);
        }
    }

    private static void line(double x1, double y1, double z1, double x2, double y2, double z2, int argb) {
        Gizmos.line(new Vec3(x1, y1, z1), new Vec3(x2, y2, z2), argb, WIDTH);
    }
}

package dev.luminel.examples;

import dev.luminel.api.LitQuads;
import dev.luminel.api.LuminelApi;

/** Draws a mod's halos over Luminel's light, never under it. */
final class LuminelHalos {
    private static final double INNER = 0.5;
    private static final double OUTER = 1.5;

    /** The mod's halos: each adds its quads, at 1 - shown(). */
    interface Halos {
        void draw(LitQuads quads);
    }

    /** Called once as the client starts, where Luminel is in use. */
    static void register(Halos halos) {
        LuminelApi.afterLights(frame -> halos.draw(frame.quads()));
    }

    /** Whether the mod's own render hook draws the halos this frame: whenever Luminel will not call. */
    static boolean drawnInOwnPass() {
        return !LuminelCheck.active || !LuminelApi.status().afterLights();
    }

    /** A soft halo on the floor round a lamp: four strips, each at full colour by the lamp and gone at the edge. */
    static void floor(LitQuads quads, double x, double y, double z, int rgb, float strength) {
        int near = Math.round(96 * strength) << 24 | rgb;
        for (int side = 0; side < 4; side++) {
            double ax = side < 2 ? -1 : 1;
            double az = side == 1 || side == 2 ? 1 : -1;
            double bx = -az;
            double bz = ax;
            quads.corner(x + ax * INNER, y, z + az * INNER, near);
            quads.corner(x + bx * INNER, y, z + bz * INNER, near);
            quads.corner(x + bx * OUTER, y, z + bz * OUTER, rgb);
            quads.corner(x + ax * OUTER, y, z + az * OUTER, rgb);
        }
    }
}

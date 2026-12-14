package dev.luminel.examples;

import dev.luminel.api.LitDrawing;
import dev.luminel.api.LitQuads;
import dev.luminel.api.LuminelApi;

/** Draws the mod's halos after lighting. */
final class LuminelHalos {
    private static final double INNER = 0.5;
    private static final double OUTER = 1.5;
    /** The registered drawing, or null before registration. */
    private static volatile LitDrawing drawing;

    /** Submits each halo at 1 - visibility. */
    interface Halos {
        void draw(LitQuads quads);
    }

    /** Registers the halos once at client startup. */
    static void register(Halos halos) {
        drawing = LuminelApi.drawAfterLights(frame -> halos.draw(frame.beforeTranslucents()));
    }

    /** Whether the mod needs to draw the halos in its own render hook. */
    static boolean drawnInOwnPass() {
        return drawing == null || !drawing.calledThisFrame();
    }

    /** Fades four strips from the base of the lamp to the outer edge of the halo. */
    static void floor(LitQuads quads, double x, double y, double z, int rgb, float strength) {
        int near = Math.round(96 * strength) << 24 | rgb;
        if (near >>> 24 == 0 || !quads.room(4)) {
            return;
        }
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

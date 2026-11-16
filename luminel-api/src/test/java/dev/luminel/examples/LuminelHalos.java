package dev.luminel.examples;

import dev.luminel.api.LuminelApi;

/** Draws a mod's halos over Luminel's light, never under it. */
final class LuminelHalos {
    /** This version's code that draws every halo at once, from the camera's place, each at 1 - shown(). */
    interface Drawing {
        void draw(double cameraX, double cameraY, double cameraZ);
    }

    /** Called once as the client starts, where Luminel is in use. */
    static void register(Drawing halos) {
        LuminelApi.afterLights(frame -> halos.draw(frame.cameraX(), frame.cameraY(), frame.cameraZ()));
    }

    /** Whether the mod's own render hook draws the halos this frame: whenever Luminel will not call. */
    static boolean drawnInOwnPass() {
        return !LuminelCheck.active || !LuminelApi.status().afterLights();
    }
}

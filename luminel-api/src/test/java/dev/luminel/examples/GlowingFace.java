package dev.luminel.examples;

import dev.luminel.api.LuminelApi;

/** Keeps the sign's artwork bright under colored light. */
final class GlowingFace {
    /** Opts into full-bright marks once at client startup. */
    static void register() {
        LuminelApi.owner("mymod").marksFullBright(true);
    }

    /** Returns the alpha to use for the vertices of the sign face. */
    static int vertexAlpha() {
        return LuminelCheck.active ? LuminelApi.FULL_BRIGHT_ALPHA : 255;
    }

    /** Whether the mod needs to draw a second copy of the face over the light. */
    static boolean drawsOwnCopy() {
        return LuminelCheck.active && LuminelApi.drawing() && !LuminelApi.status().keepsFullBright();
    }
}

package dev.luminel.examples;

import dev.luminel.api.LuminelApi;

/** A sign's glowing face: left as drawn where Luminel can, the mod's own copy over the light where it can't. */
final class GlowingFace {
    /** Called once as the client starts, where Luminel is in use. */
    static void register() {
        LuminelApi.owner("mymod").marksFullBright(true);
    }

    /** The alpha the face's vertices take. */
    static int vertexAlpha() {
        return LuminelCheck.active ? LuminelApi.FULL_BRIGHT_ALPHA : 255;
    }

    /** Whether the mod draws its own copy of the face over the light this frame, as it did before the mark. */
    static boolean drawsOwnCopy() {
        return LuminelCheck.active && LuminelApi.drawing() && !LuminelApi.status().keepsFullBright();
    }
}

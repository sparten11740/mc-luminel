package dev.luminel.render;

import dev.luminel.backend.Backend;

/**
 * This version's own renderer, which the client starts with and prefers over Veil's lights: the depth renderer on
 * 1.21.11. The renderer is not ported to 26.x yet, so there it is the backend that draws nothing, and consumers keep
 * their own fallbacks.
 */
public final class OwnRenderer {
    private OwnRenderer() {
    }

    /** Makes this version's renderer, shaping light as {@code shaping} says. */
    public static Backend make(ShapingSetting shaping) {
        //? if <26.1 {
        return new DepthLightRenderer(shaping);
        //?} else
        /*return Backend.NONE;*/
    }
}

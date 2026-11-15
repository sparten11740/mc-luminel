package dev.luminel.render;

import dev.luminel.backend.Backend;

/**
 * This version's own renderer, which the client starts with and prefers over Veil's lights: the depth renderer, on
 * 26.3's GPU API.
 */
public final class OwnRenderer {
    private OwnRenderer() {
    }

    /** Makes this version's renderer, shaping light as {@code shaping} says. */
    public static Backend make(ShapingSetting shaping) {
        return new DepthLightRenderer(shaping);
    }
}

package dev.luminel.render;

import dev.luminel.backend.Backend;

/**
 * This version's own renderer, which the client starts with and prefers over Veil's lights: the depth renderer on
 * 1.21.11, 26.1 and 26.2.
 */
public final class OwnRenderer {
    private OwnRenderer() {
    }

    /** Makes this version's renderer, shaping light as {@code shaping} says. */
    public static Backend make(ShapingSetting shaping) {
        return new DepthLightRenderer(shaping);
    }
}

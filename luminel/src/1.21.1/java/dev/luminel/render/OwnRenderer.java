package dev.luminel.render;

import dev.luminel.backend.Backend;

/**
 * This version's own renderer, which the client starts with and prefers over Veil's lights: the depth renderer, drawn
 * on 1.21.1 in plain OpenGL as it predates the render pipeline API.
 */
public final class OwnRenderer {
    private OwnRenderer() {
    }

    /** Makes this version's renderer, shaping light as {@code shaping} says. */
    public static Backend make(ShapingSetting shaping) {
        return new DepthLightRenderer(shaping);
    }
}

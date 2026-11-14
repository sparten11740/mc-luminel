package dev.luminel.render;

import dev.luminel.backend.Backend;

/**
 * This version's own renderer, which the client starts with and prefers over Veil's lights. 1.21.1 predates the
 * render pipeline API the depth renderer is written for and has no renderer of its own yet, so it is the backend that
 * draws nothing: Luminel loads, reports that it cannot draw, and consumers keep their own fallbacks.
 */
public final class OwnRenderer {
    private OwnRenderer() {
    }

    /** Makes this version's renderer, shaping light as {@code shaping} says. */
    public static Backend make(ShapingSetting shaping) {
        return Backend.NONE;
    }
}

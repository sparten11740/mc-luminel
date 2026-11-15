package dev.luminel.backend;

import dev.luminel.compat.InstalledMods;
import dev.luminel.render.DepthLightRenderer;
import dev.luminel.render.ShapingSetting;
import java.util.List;

/**
 * The backends this version of the game draws with, which the client starts with: our own renderer alone, the depth
 * renderer on 26.3's GPU API. Veil's lights exist only on Minecraft 1.21.1.
 */
public final class Backends {
    private Backends() {
    }

    /**
     * This version's backends, best first, shaping light as {@code shaping} says; {@code mods}, what the loader says of
     * other mods, is asked only where another mod's lights can draw, on 1.21.1.
     */
    public static List<Backend> make(ShapingSetting shaping, InstalledMods mods) {
        return List.of(new DepthLightRenderer(shaping));
    }
}

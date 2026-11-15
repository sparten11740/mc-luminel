package dev.luminel.backend;

import dev.luminel.compat.InstalledMods;
import dev.luminel.compat.Iris;
import dev.luminel.render.DepthLightRenderer;
import dev.luminel.render.RegisteredLightsTexture;
import dev.luminel.render.ShapingSetting;
import java.util.List;

/**
 * The backends this version of the game draws with, which the client starts with: a shader pack declaring Luminel's
 * contract first, which draws the lights inside its own lighting whenever it is in use, then our own renderer, the
 * depth renderer on the render pipeline API, drawing on 1.21.11, 26.1 and 26.2. Veil's lights exist only on Minecraft
 * 1.21.1.
 */
public final class Backends {
    private Backends() {
    }

    /**
     * This version's backends, best first, shaping light as {@code shaping} says and asking {@code iris} whether the
     * shader pack in use declares the contract; {@code mods}, what the loader says of other mods, is asked only where
     * another mod's lights can draw, on 1.21.1.
     */
    public static List<Backend> make(ShapingSetting shaping, InstalledMods mods, Iris iris) {
        return List.of(new ShaderPackBackend(iris::packDeclaresContract, new RegisteredLightsTexture()),
            new DepthLightRenderer(shaping));
    }
}

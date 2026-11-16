package dev.luminel;

import dev.luminel.backend.Backend;
import dev.luminel.compat.InstalledMods;
import dev.luminel.lights.Ship;
import dev.luminel.render.DepthLightRenderer;
import dev.luminel.render.DepthLights;
import dev.luminel.render.RegisteredLightsTexture;
import dev.luminel.render.ShaderPackBackend;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * The backends this version of the game draws with, which the client starts with: a shader pack declaring Luminel's
 * contract first, which draws the lights inside its own lighting whenever it is in use, then our own renderer, the
 * depth renderer on the game's GPU API, drawing from 1.21.11 on. Veil's lights exist only on Minecraft 1.21.1.
 */
public final class Backends {
    private Backends() {
    }

    /**
     * This version's backends, best first: {@code packDeclares} says whether the shader pack in use declares the
     * contract, and {@code nearShips} gives our renderer the ships of Sable's near the camera each frame; {@code mods},
     * what the loader says of other mods, is asked only where another mod's lights can draw, on 1.21.1.
     */
    public static List<Backend> make(InstalledMods mods, BooleanSupplier packDeclares,
        Supplier<List<Ship>> nearShips) {
        return List.of(new ShaderPackBackend(packDeclares, new RegisteredLightsTexture()),
            new DepthLights(new DepthLightRenderer(), nearShips));
    }
}

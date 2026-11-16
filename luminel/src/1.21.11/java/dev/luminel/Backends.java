package dev.luminel;

import dev.luminel.backend.Backend;
import dev.luminel.compat.InstalledMods;
import dev.luminel.render.DepthLights;
import dev.luminel.render.RegisteredLightsTexture;
import dev.luminel.render.ShaderPackBackend;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * The backends this version draws with: a shader pack declaring Luminel's contract, then our renderer on the game's
 * GPU API.
 */
public final class Backends {
    private Backends() {
    }

    /**
     * This version's backends, best first: {@code packDeclares} says whether the shader pack in use declares the
     * contract; {@code mods} goes unused, as only 1.21.1 has another mod's lights.
     */
    public static List<Backend> make(InstalledMods mods, BooleanSupplier packDeclares, DepthLights ours) {
        return List.of(new ShaderPackBackend(packDeclares, new RegisteredLightsTexture()), ours);
    }
}

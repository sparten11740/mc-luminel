package dev.luminel;

import dev.luminel.backend.Backend;
import dev.luminel.compat.InstalledMods;
import dev.luminel.compat.Veil;
import dev.luminel.render.DepthLights;
import dev.luminel.render.RegisteredLightsTexture;
import dev.luminel.render.ShaderPackBackend;
import dev.luminel.render.VeilBackend;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * The backends Minecraft 1.21.1 draws with, which the client starts with: a shader pack declaring Luminel's contract,
 * which draws the lights inside its own lighting whenever it is in use; our own depth renderer, drawn in plain OpenGL
 * as 1.21.1 predates the render pipeline API; and Veil's lights where Veil can draw them. Ours comes before Veil's, as
 * the comparison of the two decided (docs/plan.md section 5): it is the renderer every version draws with, so a mod
 * tuned on it looks the same here, and Veil costs more. The player's settings may put Veil first.
 */
public final class Backends {
    private Backends() {
    }

    /**
     * This version's backends, best first: {@code mods}, what the loader says of other mods, says whether Veil is
     * there, {@code packDeclares} whether the shader pack in use declares the contract, and {@code ours} is our
     * renderer.
     */
    public static List<Backend> make(InstalledMods mods, BooleanSupplier packDeclares, DepthLights ours) {
        return List.of(new ShaderPackBackend(packDeclares, new RegisteredLightsTexture()), ours,
            new VeilBackend(Veil.of(mods)));
    }
}

package dev.luminel;

import dev.luminel.backend.Backend;
import dev.luminel.compat.InstalledMods;
import dev.luminel.compat.Iris;
import dev.luminel.compat.Veil;
import dev.luminel.lights.Ship;
import dev.luminel.render.DepthLightRenderer;
import dev.luminel.render.DepthLights;
import dev.luminel.render.RegisteredLightsTexture;
import dev.luminel.render.ShaderPackBackend;
import dev.luminel.render.VeilBackend;
import java.util.List;
import java.util.function.Supplier;

/**
 * The backends Minecraft 1.21.1 draws with, which the client starts with: a shader pack declaring Luminel's contract,
 * which draws the lights inside its own lighting whenever it is in use; our own depth renderer, drawn in plain OpenGL
 * as 1.21.1 predates the render pipeline API; and Veil's lights where Veil can draw them. Ours comes before Veil's, as
 * the comparison of the two decided (docs/plan.md section 5): the same light looks far dimmer under Veil, so a mod
 * tuned on the renderer every version draws with would look wrong here alone, and Veil costs more below 256 lights.
 * The player's settings may put Veil first.
 */
public final class Backends {
    private Backends() {
    }

    /**
     * This version's backends, best first, asking {@code iris} whether the
     * shader pack in use declares the contract and {@code mods}, what the loader says of other mods, whether Veil is
     * there.
     * {@code nearShips} gives our renderer the ships of Sable's near the camera each frame.
     */
    public static List<Backend> make(InstalledMods mods, Iris iris, Supplier<List<Ship>> nearShips) {
        return List.of(new ShaderPackBackend(iris::packDeclaresContract, new RegisteredLightsTexture()),
            new DepthLights(new DepthLightRenderer(), nearShips), new VeilBackend(Veil.of(mods)));
    }
}

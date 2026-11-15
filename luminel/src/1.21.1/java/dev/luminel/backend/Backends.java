package dev.luminel.backend;

import dev.luminel.compat.InstalledMods;
import dev.luminel.compat.Veil;
import dev.luminel.render.DepthLightRenderer;
import dev.luminel.render.ShapingSetting;
import java.util.List;

/**
 * The backends Minecraft 1.21.1 draws with, which the client starts with: our own depth renderer, drawn in plain
 * OpenGL as 1.21.1 predates the render pipeline API, and Veil's lights where Veil can draw them. Ours comes first, as
 * the comparison of the two decided (docs/plan.md section 5): the same light looks far dimmer under Veil, so a mod
 * tuned on the renderer every version draws with would look wrong here alone, and Veil costs more below 256 lights.
 * The player's settings may put Veil first.
 */
public final class Backends {
    private Backends() {
    }

    /**
     * This version's backends, best first, shaping light as {@code shaping} says and asking {@code mods}, what the
     * loader says of other mods, whether Veil is there.
     */
    public static List<Backend> make(ShapingSetting shaping, InstalledMods mods) {
        return List.of(new DepthLightRenderer(shaping), new VeilBackend(Veil.of(mods)));
    }
}

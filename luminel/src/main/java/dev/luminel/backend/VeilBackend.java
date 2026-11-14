package dev.luminel.backend;

import dev.luminel.api.Light;
import java.util.List;
import java.util.Set;

/**
 * The slot for Veil's lights, which exist on Minecraft 1.21.1 only. It is not filled yet, so this backend is never
 * available and draws no kind. Filled, it is available on 1.21.1 when Veil is loaded, and {@link #draw} keeps a Veil
 * point light ({@code foundry.veil.api.client.render.light.PointLight}) for each light handed to it, a segment as
 * points half its reach apart, through Veil's light renderer
 * ({@code VeilRenderSystem.renderer().getLightRenderer()}), making and dropping them as the frame's lights change;
 * Veil draws them in its own deferred pipeline. Veil is touched only here, behind a mod-list check.
 */
public final class VeilBackend implements Backend {
    @Override
    public String id() {
        return "veil";
    }

    @Override
    public boolean available() {
        return false;
    }

    @Override
    public int maxLights() {
        return 0;
    }

    @Override
    public Set<Class<? extends Light>> kinds() {
        return Set.of();
    }

    @Override
    public void draw(Frame frame, List<? extends DrawnLight> lights) {
    }
}

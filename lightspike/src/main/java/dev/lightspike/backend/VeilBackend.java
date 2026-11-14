package dev.lightspike.backend;

import dev.lightspike.api.PointLight;

/**
 * The slot for Veil's lights, which exist on Minecraft 1.21.1 and not here: on 1.21.11 there is no Veil, so this
 * backend is never available. On a version with Veil, it is available when Veil is loaded, and {@link #add} makes a
 * Veil point light ({@code foundry.veil.api.client.render.light.PointLight}) through its light renderer
 * ({@code VeilRenderSystem.renderer().getLightRenderer()}), keeps it by id, and {@link #draw} does nothing, as Veil
 * draws its own lights in its deferred pipeline. Veil is touched only here, behind a mod-list check.
 */
public final class VeilBackend implements Backend {
    @Override
    public String name() {
        return "veil";
    }

    @Override
    public boolean available() {
        return false;
    }

    @Override
    public void add(int id, PointLight light) {
    }

    @Override
    public void update(int id, PointLight light) {
    }

    @Override
    public void remove(int id) {
    }

    @Override
    public void clear() {
    }

    @Override
    public void draw(Frame frame) {
    }
}

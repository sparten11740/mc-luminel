package dev.luminel.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;

/**
 * The lights on the game's particles on 1.21.1: once a frame's lights are drawn, the game draws its particles by
 * Luminel's particle shader ({@link LightShaders#particles}) in place of its own, given the blocks and textures the
 * lights were drawn with. The loaders' mixins hand over each draw of particles; should they not apply, particles keep
 * the game's light alone.
 */
public final class ParticleLights {
    /** What gives Luminel's particle shader what it reads, while the frame's particles are lit; or null. */
    private static Runnable preparing;

    private ParticleLights() {
    }

    /** Has the frame's particles lit from now on, {@code prepare} giving the shader what it reads; unlit for null. */
    static void light(Runnable prepare) {
        preparing = prepare;
    }

    /** Just before the game draws a batch of particles: by Luminel's shader instead, if lit, where it took its own. */
    public static void beforeDraw() {
        ShaderInstance ours = LightShaders.particles();
        if (preparing == null || ours == null || RenderSystem.getShader() != GameRenderer.getParticleShader()
            || !LightShaders.bindBlocks(ours, LightShaders.PARTICLE_BLOCKS)) {
            return;
        }
        preparing.run();
        RenderSystem.setShader(() -> ours);
    }
}

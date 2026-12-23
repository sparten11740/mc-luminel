package dev.luminel.render;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.TextureAtlas;

/**
 * The lights on the game's particles on 1.21.1: once a frame's lights are drawn, the game draws its particles by
 * Luminel's particle shader ({@link LightShaders#particles}) in place of its own, or by its shader of pieces
 * ({@link LightShaders#pieces}) where they sample the block atlas, given the blocks and textures the lights were drawn
 * with. The loaders' mixins hand over each draw of particles; should they not apply, particles keep
 * the game's light alone.
 */
public final class ParticleLights {
    /** What gives a particle shader of Luminel's what it reads, while the frame's particles are lit; or null. */
    private static Consumer<ShaderInstance> preparing;
    /** The game's shader Luminel's took the place of for the batch being drawn, or null for none. */
    private static ShaderInstance replaced;
    /** How many batches of particles have been drawn by Luminel's shader since last asked. */
    private static int swapped;

    private ParticleLights() {
    }

    /** Has the frame's particles lit from now on, {@code prepare} giving the shader what it reads; unlit for null. */
    static void light(Consumer<ShaderInstance> prepare) {
        preparing = prepare;
    }

    /** Just before the game draws a batch of particles: by Luminel's shader instead, if lit, where it took its own. */
    public static void beforeDraw() {
        ShaderInstance ours = pieces() && LightShaders.pieces() != null ? LightShaders.pieces()
            : LightShaders.particles();
        ShaderInstance game = RenderSystem.getShader();
        if (preparing == null || ours == null || game != GameRenderer.getParticleShader()
            || !LightShaders.bindBlocks(ours, LightShaders.LIT_POINT_BLOCKS)) {
            return;
        }
        preparing.accept(ours);
        replaced = game;
        swapped++;
        RenderSystem.setShader(() -> ours);
    }

    /** Whether the batch is of pieces of blocks and items, whose sprites both lie in the block atlas. */
    private static boolean pieces() {
        return RenderSystem.getShaderTexture(0)
            == Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).getId();
    }

    /**
     * Once the batch is drawn: the game's shader and blend mode again, for whatever draws next by the shader set; each
     * batch of particles sets its own blending.
     */
    public static void afterDraw() {
        if (replaced != null) {
            ShaderInstance game = replaced;
            replaced = null;
            RenderSystem.setShader(() -> game);
            GameBlend.restore();
        }
    }

    /** How many batches of particles Luminel's shader has drawn since last asked. */
    static int takeSwapped() {
        int taken = swapped;
        swapped = 0;
        return taken;
    }
}

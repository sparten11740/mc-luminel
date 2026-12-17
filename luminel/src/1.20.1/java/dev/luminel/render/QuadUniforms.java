package dev.luminel.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.ShaderInstance;

/** The defaults used by lit_quads before ShaderInstance supplied setDefaultUniforms. */
final class QuadUniforms {
    private QuadUniforms() {
    }

    static void apply(ShaderInstance shader) {
        shader.setSampler("Sampler0", RenderSystem.getShaderTexture(0));
        shader.safeGetUniform("ModelViewMat").set(RenderSystem.getModelViewMatrix());
        shader.safeGetUniform("ProjMat").set(RenderSystem.getProjectionMatrix());
        shader.safeGetUniform("ColorModulator").set(RenderSystem.getShaderColor());
        shader.safeGetUniform("FogStart").set(RenderSystem.getShaderFogStart());
        shader.safeGetUniform("FogEnd").set(RenderSystem.getShaderFogEnd());
        shader.safeGetUniform("FogShape").set(RenderSystem.getShaderFogShape().getIndex());
    }
}

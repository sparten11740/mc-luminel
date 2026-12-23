package dev.luminel.platform.neoforge.mixin;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderPass;
import dev.luminel.render.ParticleLights;
import java.util.Map;
import net.minecraft.client.particle.SingleQuadParticle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
//? if <26.1
import net.minecraft.client.renderer.state.QuadParticleRenderState;
//? if >=26.1 && <26.2
/*import net.minecraft.client.renderer.state.level.QuadParticleRenderState;*/
//? if >=26.2
/*import net.minecraft.client.renderer.feature.QuadParticleFeatureRenderer;*/

/**
 * Hands {@link ParticleLights} the render pass the game draws a group of particles in, and each layer's atlas and
 * pipeline, which it may swap for Luminel's. Not required: should a call change, particles keep the game's light
 * alone.
 */
//? if <26.2 {
@Mixin(QuadParticleRenderState.class)
//?} else
/*@Mixin(QuadParticleFeatureRenderer.class)*/
abstract class ParticleDrawMixin {
    /** The method drawing the layers of a group of particles. */
    //? if <26.2 {
    private static final String DRAW = "render";
    //?} else
    /*private static final String DRAW = "drawLayers";*/
    /** What a layer's pipeline is handed to: the render pass, or from 26.3 the game's cache of compiled pipelines. */
    //? if <26.3 {
    private static final String TAKES_PIPELINE =
        "Lcom/mojang/blaze3d/systems/RenderPass;setPipeline(Lcom/mojang/blaze3d/pipeline/RenderPipeline;)V";
    //?} else if >=26.4 {
    /*private static final String TAKES_PIPELINE = "Lcom/mojang/blaze3d/systems/RenderSystem;getCompiledPipeline("
        + "Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lcom/mojang/renderpearl/api/pipeline/RenderPassLayout$Subpass;)"
        + "Lcom/mojang/renderpearl/api/pipeline/CompiledRenderPipeline;";
    *///?} else {
    /*private static final String TAKES_PIPELINE = "Lcom/mojang/blaze3d/systems/RenderSystem;getCompiledPipeline("
        + "Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;)"
        + "Lcom/mojang/renderpearl/api/pipeline/CompiledRenderPipeline;";
    *///?}
    //? if <26.2 {

    @ModifyVariable(method = DRAW, require = 0, argsOnly = true, at = @At("HEAD"))
    private RenderPass luminel$drawingIn(RenderPass pass) {
        ParticleLights.drawingIn(pass);
        return pass;
    }

    @ModifyVariable(method = DRAW, require = 0, at = @At("STORE"))
    private Map.Entry<SingleQuadParticle.Layer, ?> luminel$layer(Map.Entry<SingleQuadParticle.Layer, ?> layer) {
        ParticleLights.drawingFrom(layer.getKey().textureAtlasLocation());
        return layer;
    }

    @ModifyArg(method = DRAW, require = 0, at = @At(value = "INVOKE", target = TAKES_PIPELINE))
    private RenderPipeline luminel$pipeline(RenderPipeline game) {
        return ParticleLights.pipeline(game);
    }
    //?} else {
    /*

    @ModifyVariable(method = DRAW, require = 0, argsOnly = true, at = @At("HEAD"))
    private static RenderPass luminel$drawingIn(RenderPass pass) {
        ParticleLights.drawingIn(pass);
        return pass;
    }

    @ModifyVariable(method = DRAW, require = 0, at = @At("STORE"))
    private static Map.Entry<SingleQuadParticle.Layer, ?> luminel$layer(Map.Entry<SingleQuadParticle.Layer, ?> layer) {
        ParticleLights.drawingFrom(layer.getKey().textureAtlasLocation());
        return layer;
    }

    @ModifyArg(method = DRAW, require = 0, at = @At(value = "INVOKE", target = TAKES_PIPELINE))
    private static RenderPipeline luminel$pipeline(RenderPipeline game) {
        return ParticleLights.pipeline(game);
    }
    *///?}
}

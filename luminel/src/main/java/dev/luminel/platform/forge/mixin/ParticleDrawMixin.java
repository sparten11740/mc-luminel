package dev.luminel.platform.forge.mixin;

import dev.luminel.render.ParticleLights;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Forge adds an unmapped render overload with a frustum. Only the vanilla call within it is remapped. */
@Mixin(ParticleEngine.class)
abstract class ParticleDrawMixin {
    // The five-argument vanilla overload comes first in development and only delegates to this one.
    private static final String RENDER = "render(Lcom/mojang/blaze3d/vertex/PoseStack;"
        + "Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;Lnet/minecraft/client/renderer/LightTexture;"
        + "Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;)V";
    private static final String DRAW = "Lnet/minecraft/client/particle/ParticleRenderType;end("
        + "Lcom/mojang/blaze3d/vertex/Tesselator;)V";

    @Inject(method = RENDER, require = 0, remap = false,
        at = @At(value = "INVOKE", target = DRAW, remap = true))
    private void luminel$beforeDraw(CallbackInfo callback) {
        ParticleLights.beforeDraw();
    }

    @Inject(method = RENDER, require = 0, remap = false,
        at = @At(value = "INVOKE", target = DRAW, remap = true, shift = At.Shift.AFTER))
    private void luminel$afterDraw(CallbackInfo callback) {
        ParticleLights.afterDraw();
    }
}

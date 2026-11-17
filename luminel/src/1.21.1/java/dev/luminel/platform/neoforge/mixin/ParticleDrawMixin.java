package dev.luminel.platform.neoforge.mixin;

import dev.luminel.render.ParticleLights;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hands {@link ParticleLights} the moments just before and just after the game draws each batch of particles, by
 * whichever shader it set, which may take Luminel's in its place for the batch. Not required: should the call change,
 * particles keep the game's light alone.
 */
@Mixin(ParticleEngine.class)
abstract class ParticleDrawMixin {
    /** The game's draw of a batch of particles by the shader set. */
    private static final String DRAW = "Lcom/mojang/blaze3d/vertex/BufferUploader;drawWithShader("
        + "Lcom/mojang/blaze3d/vertex/MeshData;)V";
    /** NeoForge's draw of the particles, which the game's own, taking fewer arguments, hands on to. */
    private static final String RENDER = "render(Lnet/minecraft/client/renderer/LightTexture;"
        + "Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;"
        + "Ljava/util/function/Predicate;)V";

    @Inject(method = RENDER, require = 0, at = @At(value = "INVOKE", target = DRAW))
    private void luminel$beforeDraw(CallbackInfo callback) {
        ParticleLights.beforeDraw();
    }

    @Inject(method = RENDER, require = 0, at = @At(value = "INVOKE", target = DRAW,
        shift = At.Shift.AFTER))
    private void luminel$afterDraw(CallbackInfo callback) {
        ParticleLights.afterDraw();
    }
}

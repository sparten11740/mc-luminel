package dev.luminel.platform.fabric.mixin;

import dev.luminel.render.ParticleLights;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hands {@link ParticleLights} the moment just before the game draws each batch of particles, by whichever shader it
 * set, which may take Luminel's in its place. Not required: should the call change, particles keep the game's light
 * alone.
 */
@Mixin(ParticleEngine.class)
abstract class ParticleDrawMixin {
    @Inject(method = "render", require = 0, at = @At(value = "INVOKE",
        target = "Lcom/mojang/blaze3d/vertex/BufferUploader;drawWithShader(Lcom/mojang/blaze3d/vertex/MeshData;)V"))
    private void luminel$beforeDraw(CallbackInfo callback) {
        ParticleLights.beforeDraw();
    }
}

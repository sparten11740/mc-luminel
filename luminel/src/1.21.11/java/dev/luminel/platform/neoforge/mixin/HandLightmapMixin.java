//? if <26.1 {
package dev.luminel.platform.neoforge.mixin;

import com.mojang.blaze3d.textures.GpuTextureView;
import dev.luminel.render.HandLight;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hands {@link HandLight} the lightmap the game draws by on 1.21.11, which it may swap for the hand's while the hand
 * is drawn; from 26.1 the game renderer gives the lightmap out. Not required: should the call change, the hand keeps
 * the game's light alone.
 */
@Mixin(LightTexture.class)
abstract class HandLightmapMixin {
    @Inject(method = "getTextureView", require = 0, cancellable = true, at = @At("RETURN"))
    private void luminel$lightmap(CallbackInfoReturnable<GpuTextureView> callback) {
        callback.setReturnValue(HandLight.lightmap(callback.getReturnValue()));
    }
}
//?}

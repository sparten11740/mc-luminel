package dev.luminel.platform.neoforge.mixin;

import dev.luminel.render.HandLight;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hands {@link HandLight} the moment the game has turned its lightmap on for its shaders, which it may swap for the
 * hand's while the hand is drawn. Not required: should the call change, the hand keeps the game's light alone.
 */
@Mixin(LightTexture.class)
abstract class HandLightmapMixin {
    @Inject(method = "turnOnLightLayer", require = 0, at = @At("RETURN"))
    private void luminel$turnedOn(CallbackInfo callback) {
        HandLight.turnedOn();
    }
}

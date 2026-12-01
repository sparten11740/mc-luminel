//? if >=26.1 {
/*package dev.luminel.platform.neoforge.mixin;

import dev.luminel.render.SteadyLightmap;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/^*
 * Hands {@link SteadyLightmap} the block light's flicker from 26.1, where the game works its lightmap's inputs out
 * apart from drawing it. Not required: without it the steady lightmap keeps the flicker of the game's.
 ^/
@Mixin(LightmapRenderStateExtractor.class)
abstract class LightmapFlickerMixin {
    @Shadow
    private float blockLightFlicker;

    @Inject(method = "extract", require = 0, at = @At("TAIL"))
    private void luminel$flicker(LightmapRenderState renderState, float partialTicks, CallbackInfo callback) {
        SteadyLightmap.flicker(blockLightFlicker);
    }
}
*///?}

package dev.luminel.platform.neoforge.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import dev.luminel.render.SteadyLightmap;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Has the game work {@link SteadyLightmap} out by its own code each time it works out its lightmap: first with the
 * block light's flicker held at 0 into that texture, then as it would. Not required: should the method change, the
 * light shader judges by the game's lightmap.
 */
@Mixin(LightTexture.class)
abstract class SteadyLightmapMixin {
    @Shadow
    @Final
    @Mutable
    private DynamicTexture lightTexture;
    @Shadow
    @Final
    @Mutable
    private NativeImage lightPixels;
    @Shadow
    private boolean updateLightTexture;
    @Shadow
    private float blockLightRedFlicker;

    @Shadow
    public abstract void updateLightTexture(float partialTicks);

    @Inject(method = "updateLightTexture", require = 0, at = @At("HEAD"))
    private void luminel$steadyFirst(float partialTicks, CallbackInfo callback) {
        DynamicTexture steady = updateLightTexture ? SteadyLightmap.drawInto() : null;
        if (steady == null) {
            return;
        }
        DynamicTexture game = lightTexture;
        NativeImage gamePixels = lightPixels;
        float flicker = blockLightRedFlicker;
        lightTexture = steady;
        lightPixels = steady.getPixels();
        blockLightRedFlicker = 0.0F;
        boolean ran = false;
        try {
            updateLightTexture(partialTicks);
            ran = true;
        } finally {
            lightTexture = game;
            lightPixels = gamePixels;
            blockLightRedFlicker = flicker;
            updateLightTexture = true;
            SteadyLightmap.drawnInto(steady, ran);
        }
    }
}

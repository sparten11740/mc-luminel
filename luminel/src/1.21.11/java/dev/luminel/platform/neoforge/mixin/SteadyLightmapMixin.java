package dev.luminel.platform.neoforge.mixin;

import com.mojang.blaze3d.textures.GpuTextureView;
import dev.luminel.render.SteadyLightmap;
import net.minecraft.client.renderer.MappableRingBuffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//? if <26.1 {
import net.minecraft.client.renderer.LightTexture;
//?} else {
/*import net.minecraft.client.renderer.Lightmap;
import net.minecraft.client.renderer.state.LightmapRenderState;
*///?}

/**
 * Has the game draw {@link SteadyLightmap} by its own code each time it draws its lightmap: first with the block
 * light's flicker held at 0 into that texture from that ring, then as it would. Not required: should the method
 * change, the light shader judges by the game's lightmap.
 */
//? if <26.1 {
@Mixin(LightTexture.class)
//?} else
/*@Mixin(Lightmap.class)*/
abstract class SteadyLightmapMixin {
    @Shadow
    @Final
    @Mutable
    private GpuTextureView textureView;
    @Shadow
    @Final
    @Mutable
    private MappableRingBuffer ubo;
    //? if <26.1 {
    @Shadow
    private boolean updateLightTexture;
    @Shadow
    private float blockLightRedFlicker;

    @Shadow
    public abstract void updateLightTexture(float partialTicks);

    @Inject(method = "updateLightTexture", require = 0, at = @At("HEAD"))
    private void luminel$steadyFirst(float partialTicks, CallbackInfo callback) {
        GpuTextureView steady = updateLightTexture ? SteadyLightmap.drawInto() : null;
        if (steady == null) {
            return;
        }
        GpuTextureView game = textureView;
        MappableRingBuffer gameRing = ubo;
        float flicker = blockLightRedFlicker;
        textureView = steady;
        ubo = SteadyLightmap.ring(gameRing);
        blockLightRedFlicker = 0.0F;
        boolean ran = false;
        try {
            updateLightTexture(partialTicks);
            ran = true;
        } finally {
            textureView = game;
            ubo = gameRing;
            blockLightRedFlicker = flicker;
            updateLightTexture = true;
            SteadyLightmap.drawnInto(ran);
        }
    }
    //?} else {
    /*@Shadow
    public abstract void render(LightmapRenderState renderState);

    @Inject(method = "render", require = 0, at = @At("HEAD"))
    private void luminel$steadyFirst(LightmapRenderState renderState, CallbackInfo callback) {
        GpuTextureView steady = renderState.needsUpdate ? SteadyLightmap.drawInto() : null;
        if (steady == null) {
            return;
        }
        GpuTextureView game = textureView;
        MappableRingBuffer gameRing = ubo;
        float factor = renderState.blockFactor;
        textureView = steady;
        ubo = SteadyLightmap.ring(gameRing);
        renderState.blockFactor = SteadyLightmap.steadyFactor(factor);
        boolean ran = false;
        try {
            render(renderState);
            ran = true;
        } finally {
            textureView = game;
            ubo = gameRing;
            renderState.blockFactor = factor;
            SteadyLightmap.drawnInto(ran);
        }
    }
    *///?}
}

package dev.luminel.platform.shared.mixin;

import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.pipeline.ShaderSource;
import dev.luminel.render.LatePipelines;
import dev.luminel.render.PipelineLayouts;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hands out the shader sources of the game's pipeline cache, and tells of their end. */
@Mixin(PipelineCache.class)
abstract class ShaderSourceMixin implements PipelineLayouts.Sources {
    @Shadow
    @Final
    private ShaderSource shaderSource;

    @Override
    public ShaderSource luminel$source() {
        return shaderSource;
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void luminel$closing(CallbackInfo callback) {
        LatePipelines.closing();
    }
}

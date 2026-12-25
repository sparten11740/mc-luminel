//? if >=26.3 && <26.4 {
/*package dev.luminel.platform.neoforge.mixin;

import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import dev.luminel.render.LatePipelines;
import dev.luminel.render.LoadedPipelines;
import java.util.Map;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/^*
 * Reads only the completed builds, as PipelineCache.get would try to compile a missing pipeline again, and tells of the
 * cache's end.
 ^/
@Mixin(PipelineCache.class)
abstract class PipelineCacheMixin implements LoadedPipelines.Cache, LatePipelines.Sources {
    @Shadow
    @Final
    private Map<?, ?> cache;
    @Shadow
    @Final
    private ShaderSource shaderSource;

    @Override
    public Map<?, ?> luminel$builds() {
        return cache;
    }

    @Override
    public ShaderSource luminel$source() {
        return shaderSource;
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void luminel$closing(CallbackInfo callback) {
        LatePipelines.closing();
    }
}
*///?}

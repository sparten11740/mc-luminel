//? if >=26.3 && <26.4 {
/*package dev.luminel.platform.neoforge.mixin;

import com.mojang.blaze3d.pipeline.PipelineCache;
import dev.luminel.render.LoadedPipelines;
import java.util.Map;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/^* Reads only the completed builds. PipelineCache.get would try to compile a missing pipeline again. ^/
@Mixin(PipelineCache.class)
abstract class PipelineCacheMixin implements LoadedPipelines.Cache {
    @Shadow
    @Final
    private Map<?, ?> cache;

    @Override
    public Map<?, ?> luminel$builds() {
        return cache;
    }
}
*///?}

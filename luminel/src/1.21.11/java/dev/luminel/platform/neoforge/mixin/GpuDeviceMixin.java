//? if >=26.3 && <26.4 {
/*package dev.luminel.platform.neoforge.mixin;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.frontend.FrontendGpuDevice;
import dev.luminel.render.LatePipelines;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/^* Has the driver's own threads compile Luminel's pipelines first as the game loads its shaders. ^/
@Mixin(FrontendGpuDevice.class)
abstract class GpuDeviceMixin {
    @Inject(method = "compilePipeline", at = @At("RETURN"), cancellable = true, require = 0)
    private void luminel$ahead(RenderPipeline pipeline, ShaderSource source, Executor workers,
        CallbackInfoReturnable<CompletableFuture<CompiledRenderPipeline.Pending>> callback) {
        callback.setReturnValue(LatePipelines.atLoad(pipeline, callback.getReturnValue()));
    }
}
*///?}

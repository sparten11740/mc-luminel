package dev.luminel.platform.shared.mixin;

import com.mojang.blaze3d.pipeline.PipelineCache;
import dev.luminel.render.PipelineLayouts;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep optional compilation within the reload that owns the shader sources. */
@Mixin(ShaderManager.class)
abstract class ShaderManagerMixin {
    @Unique
    private PipelineCache luminel$cache;

    @ModifyArg(method = "apply", at = @At(value = "INVOKE",
        target = "Lcom/mojang/blaze3d/systems/RenderSystem;setCurrentPipelineCache("
            + "Lcom/mojang/blaze3d/pipeline/PipelineCache;)Lcom/mojang/blaze3d/pipeline/PipelineCache;"))
    private PipelineCache luminel$installed(PipelineCache cache) {
        luminel$cache = cache;
        return cache;
    }

    @Inject(method = "reload", at = @At("RETURN"), cancellable = true)
    private void luminel$compile(PreparableReloadListener.SharedState state, Executor workers,
        PreparableReloadListener.PreparationBarrier barrier, Executor render,
        CallbackInfoReturnable<CompletableFuture<Void>> callback) {
        callback.setReturnValue(callback.getReturnValue().thenComposeAsync(
            ignored -> PipelineLayouts.compile(luminel$cache, workers, render), render));
    }
}

//? if >=26.3 && <26.4 {
/*package dev.luminel.platform.neoforge.mixin;

import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.luminel.render.LoadedPipelines;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/^* Follows the game's installed cache, including a replacement after a resource reload. ^/
@Mixin(RenderSystem.class)
abstract class RenderSystemMixin {
    @Inject(method = "setCurrentPipelineCache", at = @At("RETURN"), require = 0)
    private static void luminel$installed(PipelineCache cache, CallbackInfoReturnable<PipelineCache> callback) {
        LoadedPipelines.install(cache);
    }
}
*///?}

//? if >=26.3 && <26.4 {
/*package dev.luminel.platform.neoforge.mixin;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import dev.luminel.render.LatePipelines;
import java.util.List;
import net.minecraft.client.renderer.RenderPipelines;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/^* Has the game compile the pipelines a mod is known to need by now, too, each time it loads its shaders. ^/
@Mixin(RenderPipelines.class)
abstract class RenderPipelinesMixin {
    @Inject(method = "optionalPipelines", at = @At("RETURN"), cancellable = true, require = 0)
    private static void luminel$withMasks(CallbackInfoReturnable<List<RenderPipeline>> callback) {
        callback.setReturnValue(LatePipelines.withThoseAtStart(callback.getReturnValue()));
    }
}
*///?}

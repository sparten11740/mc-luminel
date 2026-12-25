//? if >=26.3 && <26.4 {
/*package dev.luminel.platform.neoforge.mixin;

import com.mojang.renderpearl.backend.api.BackendRenderPipeline;
import com.mojang.renderpearl.backend.opengl.GlPipelineRecompiler;
import dev.luminel.render.LatePipelines;
import java.util.Map;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/^* Hands on the text OpenGL's driver is about to be given, for its own threads to compile first. ^/
@Mixin(GlPipelineRecompiler.class)
abstract class StageTextMixin {
    @Inject(method = "decompileShaders", at = @At("RETURN"), require = 0)
    private void luminel$translated(BackendRenderPipeline.CreateInfo info,
        CallbackInfoReturnable<Map<BackendRenderPipeline.CreateInfo.Shader, String>> callback) {
        Map<BackendRenderPipeline.CreateInfo.Shader, String> texts = callback.getReturnValue();
        if (texts != null) {
            LatePipelines.translated(info.name(), info.shaders().stream().map(texts::get).toList());
        }
    }
}
*///?}

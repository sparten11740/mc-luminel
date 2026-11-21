package dev.luminel.platform.neoforge.mixin;

import dev.luminel.StartedClient;
import dev.luminel.render.TranslucentTerrain;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hands the client ({@link StartedClient}) the moment just before the translucent terrain is drawn, which no NeoForge
 * stage marks: the particles NeoForge draws before that terrain are behind it then; and {@link TranslucentTerrain} the
 * sections it is drawn from. Not required: should the call change, translucent terrain goes unlit.
 */
@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
    @Shadow
    @Final
    private ObjectArrayList<SectionRenderDispatcher.RenderSection> visibleSections;

    @Inject(method = "renderLevel", require = 0, at = @At(value = "INVOKE_STRING",
        target = "Lnet/minecraft/util/profiling/ProfilerFiller;popPush(Ljava/lang/String;)V",
        args = "ldc=translucent"))
    private void luminel$beforeTranslucents(CallbackInfo callback) {
        TranslucentTerrain.drawing(visibleSections);
        StartedClient.beforeTranslucents();
    }
}

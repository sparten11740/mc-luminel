//? if >=26.4 {
/*package dev.luminel.platform.fabric.mixin;

import com.mojang.renderpearl.api.commands.RenderPass;
import dev.luminel.SolidPass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/^* Has Fabric API hand other mods the pass open in place of the game's, which it keeps from before the lights. ^/
@Mixin(targets = "net.fabricmc.fabric.impl.client.rendering.level.LevelRenderContextImpl", remap = false)
abstract class LevelRenderContextMixin {
    @Inject(method = "renderPass", at = @At("RETURN"), cancellable = true)
    private void luminel$openPass(CallbackInfoReturnable<RenderPass> callback) {
        callback.setReturnValue(SolidPass.inPlaceOf(callback.getReturnValue()));
    }
}
*///?}

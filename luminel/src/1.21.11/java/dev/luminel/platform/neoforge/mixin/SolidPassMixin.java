//? if >=26.3 {
/*package dev.luminel.platform.neoforge.mixin;

import com.mojang.blaze3d.systems.RenderPass;
import dev.luminel.SolidPass;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/^*
 * Hands {@link SolidPass} the moments inside 26.3's main render pass that no event can use, the pass being open: the
 * end of its solid part and the translucent terrain drawn, each given the open pass and answering the one the game
 * goes on with. Not required: should a call change, the lights go on once the main pass has closed, as before.
 ^/
@Mixin(LevelRenderer.class)
abstract class SolidPassMixin {
    private static final String CLASSIC = "executeClassicTransparency";
    private static final String IMPROVED = "executeOit";
    /^* The draw of a group of the terrain's layers, of which the classic transparent part draws the translucent. ^/
    private static final String TERRAIN = "Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;renderGroup("
        + "Lnet/minecraft/client/renderer/chunk/ChunkSectionLayerGroup;"
        + "Lcom/mojang/renderpearl/api/commands/RenderPass;Lcom/mojang/renderpearl/api/textures/GpuSampler;"
        //? if >=26.4 {
        /^+ "Lcom/mojang/renderpearl/api/textures/GpuTextureView;"
        + "Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender$ImprovedFogTextures;ZZ)V";
        ^///?} else
        + "Lcom/mojang/renderpearl/api/textures/GpuTextureView;Z)V";

    @ModifyVariable(method = CLASSIC, require = 0, argsOnly = true, at = @At("HEAD"))
    private RenderPass luminel$atSolid(RenderPass open) {
        return SolidPass.atSolid(open);
    }

    @ModifyVariable(method = CLASSIC, require = 0, argsOnly = true,
        at = @At(value = "INVOKE", target = TERRAIN, shift = At.Shift.AFTER))
    private RenderPass luminel$afterTranslucentTerrain(RenderPass open) {
        return SolidPass.afterTranslucentTerrain(open);
    }

    @Inject(method = CLASSIC, require = 0, at = @At("RETURN"))
    private void luminel$afterClassic(CallbackInfo callback) {
        SolidPass.afterTransparency();
    }

    @Inject(method = IMPROVED, require = 0, at = @At("HEAD"))
    private void luminel$atSolidClosed(CallbackInfo callback) {
        SolidPass.atSolid();
    }

    @Inject(method = IMPROVED, require = 0, at = @At("RETURN"))
    private void luminel$afterImproved(CallbackInfo callback) {
        SolidPass.afterTransparency();
    }
}
*///?}

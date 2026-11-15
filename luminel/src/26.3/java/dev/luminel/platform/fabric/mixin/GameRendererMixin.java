package dev.luminel.platform.fabric.mixin;

import dev.luminel.platform.fabric.FabricRendering;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hands Fabric's render wiring ({@link FabricRendering}) the one moment Fabric's events do not: the game renderer's
 * call to the level renderer returning, once the whole level is drawn and before the hand is, where the lights go
 * under a shader pack. It points at 26.3's call by its full signature and is not required: on another version it
 * finds nothing and does nothing.
 */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    /** The game renderer's call to the level renderer on 26.3, by its full signature. */
    private static final String RENDER_LEVEL = "Lnet/minecraft/client/renderer/LevelRenderer;render("
        + "Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Z"
        + "Lnet/minecraft/client/renderer/state/level/CameraRenderState;"
        + "Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;Lorg/joml/Vector4f;ZZ)V";

    @Inject(method = "renderLevel", require = 0,
        at = @At(value = "INVOKE", target = RENDER_LEVEL, shift = At.Shift.AFTER))
    private void luminel$afterLevel(CallbackInfo callback) {
        FabricRendering.afterLevel();
    }
}

package dev.luminel.platform.fabric.mixin;

import dev.luminel.platform.fabric.FabricRendering;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hands Fabric's render wiring ({@link FabricRendering}) what Fabric's events do not: the projection the game renderer
 * draws the level with, view bobbing and screen effects included, taken from its call to the level renderer, and the
 * moment that call returns, once the whole level is drawn, where the lights go under a shader pack. Both point at
 * 1.21.11's call by its full signature and are not required: on another version they find nothing and do nothing,
 * and FabricRendering says so in the log if the projection never comes.
 */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    /** The game renderer's call to the level renderer on 1.21.11, by its full signature. */
    private static final String RENDER_LEVEL = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel("
        + "Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lnet/minecraft/client/DeltaTracker;Z"
        + "Lnet/minecraft/client/Camera;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;"
        + "Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z)V";

    @ModifyArg(method = "renderLevel", require = 0, index = 5, at = @At(value = "INVOKE", target = RENDER_LEVEL))
    private Matrix4f luminel$keepProjection(Matrix4f projection) {
        FabricRendering.keepProjection(projection);
        return projection;
    }

    @Inject(method = "renderLevel", require = 0,
        at = @At(value = "INVOKE", target = RENDER_LEVEL, shift = At.Shift.AFTER))
    private void luminel$afterLevel(CallbackInfo callback) {
        FabricRendering.afterLevel();
    }
}

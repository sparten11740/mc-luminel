package dev.luminel.platform.fabric.mixin;

import dev.luminel.platform.fabric.FabricRendering;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hands Fabric's render wiring ({@link FabricRendering}) the one moment Fabric's events do not: the game renderer's
 * call to the level renderer returning, once the whole level is drawn, where the lights go under a shader pack. It
 * points at each version's call by its full signature and is not required: should the call change, it finds nothing
 * and does nothing.
 */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    /** The game renderer's call to the level renderer, by its full signature, as this version has it. */
    //? if <26.1 {
    private static final String RENDER_LEVEL = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel("
        + "Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lnet/minecraft/client/DeltaTracker;Z"
        + "Lnet/minecraft/client/Camera;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;"
        + "Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z)V";
    //?}
    //? if >=26.1 && <26.2 {
    /*private static final String RENDER_LEVEL = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel("
        + "Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lnet/minecraft/client/DeltaTracker;Z"
        + "Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lorg/joml/Matrix4fc;"
        + "Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z"
        + "Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;)V";
    *///?}
    //? if >=26.2 && <26.3 {
    /*private static final String RENDER_LEVEL = "Lnet/minecraft/client/renderer/LevelRenderer;render("
        + "Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lnet/minecraft/client/DeltaTracker;Z"
        + "Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lorg/joml/Matrix4fc;"
        + "Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z)V";
    *///?}
    //? if >=26.3 {
    /*private static final String RENDER_LEVEL = "Lnet/minecraft/client/renderer/LevelRenderer;render("
        + "Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Z"
        + "Lnet/minecraft/client/renderer/state/level/CameraRenderState;"
        + "Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;Lorg/joml/Vector4f;ZZ)V";
    *///?}

    @Inject(method = "renderLevel", require = 0,
        at = @At(value = "INVOKE", target = RENDER_LEVEL, shift = At.Shift.AFTER))
    private void luminel$afterLevel(CallbackInfo callback) {
        FabricRendering.afterLevel();
    }
}

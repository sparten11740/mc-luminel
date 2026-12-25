package dev.luminel.platform.fabric.mixin;

import dev.luminel.platform.fabric.FabricRendering;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hands {@link FabricRendering} the moment the whole level is drawn, where the lights go under a shader pack, as no
 * Fabric event marks it. It is not required: should the call change, it does nothing.
 */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    /**
     * The game renderer's call to the level renderer: from 26.1, whose names are the game's own, by its name alone, as
     * what it takes changes with nearly every version.
     */
    //? if <26.1 {
    private static final String RENDER_LEVEL = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel("
        + "Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lnet/minecraft/client/DeltaTracker;Z"
        + "Lnet/minecraft/client/Camera;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;"
        + "Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z)V";
    //?} else if <26.2 {
    /*private static final String RENDER_LEVEL = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel";
    *///?} else
    /*private static final String RENDER_LEVEL = "Lnet/minecraft/client/renderer/LevelRenderer;render";*/

    @Inject(method = "renderLevel", require = 0,
        at = @At(value = "INVOKE", target = RENDER_LEVEL, shift = At.Shift.AFTER))
    private void luminel$afterLevel(CallbackInfo callback) {
        FabricRendering.afterLevel();
    }
}

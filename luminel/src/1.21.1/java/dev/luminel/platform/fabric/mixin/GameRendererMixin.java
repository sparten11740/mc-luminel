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
    /** The game renderer's call to the level renderer on 1.21.1, by its full signature. */
    //? if >=1.21.1 {
    private static final String RENDER_LEVEL = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel("
        + "Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/Camera;"
        + "Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;"
        + "Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V";
    //?} else {
    /*private static final String RENDER_LEVEL = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel("
        + "Lcom/mojang/blaze3d/vertex/PoseStack;FJZLnet/minecraft/client/Camera;"
        + "Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;"
        + "Lorg/joml/Matrix4f;)V";
    *///?}

    @Inject(method = "renderLevel", require = 0,
        at = @At(value = "INVOKE", target = RENDER_LEVEL, shift = At.Shift.AFTER))
    private void luminel$afterLevel(CallbackInfo callback) {
        FabricRendering.afterLevel();
    }
}

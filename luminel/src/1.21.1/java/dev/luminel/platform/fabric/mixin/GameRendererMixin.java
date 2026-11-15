package dev.luminel.platform.fabric.mixin;

import dev.luminel.platform.fabric.FabricRendering;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hands Fabric's render wiring ({@link FabricRendering}) what Fabric's events do not: the moment the game renderer's
 * call to the level renderer returns, once the whole level is drawn, where the lights go under a shader pack. It
 * points at 1.21.1's call by its full signature and is not required: on another version it finds nothing and does
 * nothing.
 */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    /** The game renderer's call to the level renderer on 1.21.1, by its full signature. */
    private static final String RENDER_LEVEL = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel("
        + "Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/Camera;"
        + "Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;"
        + "Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V";

    @Inject(method = "renderLevel", require = 0,
        at = @At(value = "INVOKE", target = RENDER_LEVEL, shift = At.Shift.AFTER))
    private void luminel$afterLevel(CallbackInfo callback) {
        FabricRendering.afterLevel();
    }
}

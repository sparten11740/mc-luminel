package dev.luminel.platform.neoforge.mixin;

import dev.luminel.render.HandLight;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//? if >=26.1 {
/*import com.mojang.blaze3d.textures.GpuTextureView;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
*///?}

/**
 * Tells {@link HandLight} when the game draws the first-person hand and what it holds, and from 26.1 hands it the
 * lightmap the game draws by, which it may swap for the hand's meanwhile. Not required: should a call change, the
 * hand keeps the game's light alone.
 */
@Mixin(GameRenderer.class)
abstract class HandDrawMixin {
    private static final String HAND = "renderItemInHand";
    /** The first call there once what the level left over is drawn, before anything of the hand. */
    private static final String BEFORE_HAND = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V";
    /** The method by whose end the hand is drawn: before 26.2 it waits for the screen effects, the level's last. */
    //? if <26.2 {
    private static final String HAND_DRAWN_IN = "renderLevel";
    //?} else
    /*private static final String HAND_DRAWN_IN = HAND;*/

    @Inject(method = HAND, require = 0, at = @At(value = "INVOKE", target = BEFORE_HAND))
    private void luminel$beforeHand(CallbackInfo callback) {
        HandLight.drawing(true);
    }

    @Inject(method = HAND_DRAWN_IN, require = 0, at = @At("RETURN"))
    private void luminel$afterHand(CallbackInfo callback) {
        HandLight.drawing(false);
    }
    //? if <26.2 {

    /** Before 26.2 the hand's drawing ends with the one flush of renderLevel's buffers; its return is a fallback. */
    @Inject(method = HAND_DRAWN_IN, require = 0, at = @At(value = "INVOKE", shift = At.Shift.AFTER,
        target = "Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;endBatch()V"))
    private void luminel$handFlushed(CallbackInfo callback) {
        HandLight.drawing(false);
    }
    //?}
    //? if >=26.1 {
    /*

    @Inject(method = "lightmap", require = 0, cancellable = true, at = @At("RETURN"))
    private void luminel$lightmap(CallbackInfoReturnable<GpuTextureView> callback) {
        callback.setReturnValue(HandLight.lightmap(callback.getReturnValue()));
    }
    *///?}
}

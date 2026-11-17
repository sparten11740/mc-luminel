package dev.luminel.platform.neoforge.mixin;

import dev.luminel.render.HandLight;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tells {@link HandLight} when the game draws the first-person hand and what it holds. Not required: should a call
 * change, the hand keeps the game's light alone.
 */
@Mixin(GameRenderer.class)
abstract class HandDrawMixin {
    private static final String HAND = "renderItemInHand";
    /** The first call there that the hand's drawing begins with. */
    private static final String BEFORE_HAND = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V";

    @Inject(method = HAND, require = 0, at = @At(value = "INVOKE", target = BEFORE_HAND))
    private void luminel$beforeHand(CallbackInfo callback) {
        HandLight.drawing(true);
    }

    @Inject(method = HAND, require = 0, at = @At("RETURN"))
    private void luminel$afterHand(CallbackInfo callback) {
        HandLight.drawing(false);
    }
}

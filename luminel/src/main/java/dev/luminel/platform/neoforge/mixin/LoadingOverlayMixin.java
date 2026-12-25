package dev.luminel.platform.neoforge.mixin;

import dev.luminel.client.LoadingLine;
import net.minecraft.client.gui.screens.LoadingOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//? if >=26.1 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
*///?} else
import net.minecraft.client.gui.GuiGraphics;

/** Says on the game's loading screen how far Luminel's shaders have compiled. */
@Mixin(LoadingOverlay.class)
abstract class LoadingOverlayMixin {
    //? if >=26.4 {
    /*@Inject(method = "extractRenderState", at = @At("TAIL"))
    private void luminel$preparing(GuiGraphicsExtractor graphics, CallbackInfo callback) {
    *///?} else if >=26.1 {
    /*@Inject(method = "extractRenderState", at = @At("TAIL"))
    private void luminel$preparing(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick,
        CallbackInfo callback) {
    *///?} else {
    @Inject(method = "render", at = @At("TAIL"))
    private void luminel$preparing(GuiGraphics graphics, int mouseX, int mouseY, float partialTick,
        CallbackInfo callback) {
    //?}
        LoadingLine.draw(graphics);
    }
}

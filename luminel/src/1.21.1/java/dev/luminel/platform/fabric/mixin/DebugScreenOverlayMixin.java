package dev.luminel.platform.fabric.mixin;

import dev.luminel.platform.fabric.FabricEntrypoint;
import java.util.List;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Adds Luminel's line to the debug screen's game information, which no Fabric event reaches. It is not required:
 * should the method change, it finds nothing and does nothing.
 */
@Mixin(DebugScreenOverlay.class)
abstract class DebugScreenOverlayMixin {
    @Inject(method = "getGameInformation", require = 0, at = @At("RETURN"))
    private void luminel$addLine(CallbackInfoReturnable<List<String>> callback) {
        String line = FabricEntrypoint.debugScreenLine();
        if (line != null) {
            callback.getReturnValue().add(line);
        }
    }
}

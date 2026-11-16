package dev.luminel.platform.fabric.mixin;

import dev.luminel.Luminel;
import dev.luminel.platform.fabric.FabricEntrypoint;
import net.minecraft.client.gui.components.debug.DebugEntrySystemSpecs;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds Luminel's line to the debug screen beside the system's, which the debug screen shows by default, as Fabric
 * registers no entries of its own there. It is not required: should the entry change, it finds nothing and does
 * nothing.
 */
@Mixin(DebugEntrySystemSpecs.class)
abstract class DebugEntrySystemSpecsMixin {
    /** The group Luminel's line is shown in, apart from the system's lines. */
    private static final Identifier GROUP = Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "lights");

    @Inject(method = "display", require = 0, at = @At("TAIL"))
    private void luminel$addLine(DebugScreenDisplayer displayer, Level level, LevelChunk clientChunk,
        LevelChunk serverChunk, CallbackInfo callback) {
        String line = FabricEntrypoint.debugScreenLine();
        if (line != null) {
            displayer.addToGroup(GROUP, line);
        }
    }
}

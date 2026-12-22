package dev.luminel.platform.fabric.mixin;

import dev.luminel.Luminel;
import dev.luminel.StartedClient;
import java.util.List;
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
 * Adds Luminel's line to the debug screen beside the system's, shown by default, as Fabric registers no entries of its
 * own there. It is not required: should the entry change, it does nothing.
 */
@Mixin(DebugEntrySystemSpecs.class)
abstract class DebugScreenMixin {
    /** The group Luminel's line is shown in, apart from the system's lines. */
    //? if >=26.4 {
    /*private static final net.minecraft.client.gui.components.debug.DebugGroup GROUP =
        net.minecraft.client.gui.components.debug.DebugGroup.Builder.titleless().build();
    *///?} else
    private static final Identifier GROUP = Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "lights");

    @Inject(method = "display", require = 0, at = @At("TAIL"))
    private void luminel$addLine(DebugScreenDisplayer displayer, Level level, LevelChunk clientChunk,
        LevelChunk serverChunk, CallbackInfo callback) {
        //? if >=26.4 {
        /*String line = StartedClient.debugScreenLine();
        if (line != null) {
            displayer.addToGroup(GROUP, line);
        }
        *///?} else {
        // Cut short: the screen may put the group in its right-hand column, where one long line runs over the left.
        List<String> lines = StartedClient.debugScreenLines();
        if (lines != null) {
            displayer.addToGroup(GROUP, lines);
        }
        //?}
    }
}

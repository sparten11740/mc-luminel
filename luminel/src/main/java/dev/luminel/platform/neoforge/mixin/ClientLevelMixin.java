package dev.luminel.platform.neoforge.mixin;

import dev.luminel.platform.neoforge.NeoForgeEntrypoint;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hands the client ({@link NeoForgeEntrypoint}) what no NeoForge event does: each block the client level changes, with
 * its new state, for the grid of blocks that stop light. Every change the client makes to a block, from the server or
 * its own prediction, reaches the level's setBlocksDirty, the same on every version Luminel serves. It is not
 * required: should the method change, it finds nothing and does nothing, and the grid's safety net still reads every
 * section again in turn.
 */
@Mixin(ClientLevel.class)
abstract class ClientLevelMixin {
    @Inject(method = "setBlocksDirty", require = 0, at = @At("HEAD"))
    private void luminel$blockChanged(BlockPos pos, BlockState before, BlockState after, CallbackInfo callback) {
        NeoForgeEntrypoint.blockChanged(pos, after);
    }
}

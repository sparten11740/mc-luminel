package dev.luminel.platform.neoforge.mixin;

import dev.luminel.StartedClient;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hands the client ({@link StartedClient}) each block the client level changes, which no NeoForge event does: every
 * change, from the server or the client's own prediction, reaches setBlocksDirty. Not required: should the method
 * change, the grid's safety net still reads every section again in turn.
 */
@Mixin(ClientLevel.class)
abstract class ClientLevelMixin {
    @Inject(method = "setBlocksDirty", require = 0, at = @At("HEAD"))
    private void luminel$blockChanged(BlockPos pos, BlockState before, BlockState after, CallbackInfo callback) {
        StartedClient.blockChanged(pos, before, after);
    }
}

package dev.luminel.platform.fabric.mixin;

import dev.luminel.platform.fabric.FabricEntrypoint;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hands the client ({@link FabricEntrypoint}) what no Fabric event does: each section of the client level whose light
 * the game's light engine has changed, for the grid of the game's light round the camera. The engine tells the chunk
 * cache of every section it relights, which has the section drawn again, the same on every version Luminel serves. It
 * is not required: should the method change, it finds nothing and does nothing, and the grid's safety net still reads
 * every section again in turn.
 */
@Mixin(ClientChunkCache.class)
abstract class ClientChunkCacheMixin {
    @Inject(method = "onLightUpdate", require = 0, at = @At("HEAD"))
    private void luminel$lightChanged(LightLayer layer, SectionPos section, CallbackInfo callback) {
        FabricEntrypoint.lightChanged(section.x(), section.y(), section.z());
    }
}

package dev.luminel.platform.neoforge.mixin;

import dev.luminel.StartedClient;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hands the client ({@link StartedClient}) each section whose light the game's light engine changed, which no NeoForge
 * event does: the engine tells the chunk cache of every section it relights. Not required: should the method change,
 * the grid's safety net still reads every section again in turn.
 */
@Mixin(ClientChunkCache.class)
abstract class ClientChunkCacheMixin {
    @Inject(method = "onLightUpdate", require = 0, at = @At("HEAD"))
    private void luminel$lightChanged(LightLayer layer, SectionPos section, CallbackInfo callback) {
        StartedClient.lightChanged(section.x(), section.y(), section.z());
    }
}

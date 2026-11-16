package dev.luminel.platform.fabric;

import dev.luminel.LuminelClient;
import dev.luminel.client.LuminelCommand;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;

/**
 * Starts the library on Fabric, as fabric.mod.json's client entry point: the mod is marked for clients only, so a
 * dedicated server never loads it. It starts the client with Fabric's mod list and config folder, ticks it each client
 * tick, registers the command, tells it of chunks arriving in the client level and leaving it, and hands the rest to
 * this version's {@link FabricRendering}, which wires the game's render events to it. Block and light changes and the
 * debug screen's line, which no Fabric event reaches, go through the mixins.
 */
public final class FabricEntrypoint implements ClientModInitializer {
    /** How the command answers a Fabric client command source. */
    private static final LuminelCommand.Feedback<FabricClientCommandSource> FEEDBACK = new LuminelCommand.Feedback<>() {
        @Override
        public void success(FabricClientCommandSource source, Component message) {
            source.sendFeedback(message);
        }

        @Override
        public void failure(FabricClientCommandSource source, Component message) {
            source.sendError(message);
        }
    };

    @Override
    public void onInitializeClient() {
        LuminelClient client = LuminelClient.start(FabricEntrypoint::modVersion,
            FabricLoader.getInstance().getConfigDir());
        FabricRendering.wire(client);
        FabricResources.wire(client.blockLightPacks());
        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> client.tick());
        ClientCommandRegistrationCallback.EVENT.register(
            (dispatcher, buildContext) -> LuminelCommand.register(dispatcher, client, FEEDBACK));
        ClientChunkEvents.CHUNK_LOAD.register((level, chunk) -> client.chunkArrived(chunk));
        ClientChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> client.chunkLeft(chunk));
    }

    /** The version of the mod with that id, as Fabric's loader has it, or null when it is not loaded. */
    private static String modVersion(String modId) {
        return FabricLoader.getInstance().getModContainer(modId)
            .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse(null);
    }
}

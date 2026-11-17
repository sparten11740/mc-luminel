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
 * Starts the library on Fabric as fabric.mod.json's client entry point, the mod marked client-only: it starts and ticks
 * the client, registers the command and tells it of chunks; {@link FabricRendering} wires the render events, and the
 * mixins hand over block and light changes and the debug screen's line.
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
        FabricResources.wire(client.lightFiles(), client.depthLights().particleShaders());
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

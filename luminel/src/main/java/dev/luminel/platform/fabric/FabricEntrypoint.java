package dev.luminel.platform.fabric;

import dev.luminel.LuminelClient;
import dev.luminel.backend.Backends;
import dev.luminel.client.ClientConfig;
import dev.luminel.client.DebugReport;
import dev.luminel.client.LuminelCommand;
import dev.luminel.compat.Iris;
import dev.luminel.compat.PlayTests;
import dev.luminel.compat.Sable;
import dev.luminel.render.ShapingSetting;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Starts the library on Fabric, as fabric.mod.json's client entry point: the mod is marked for clients only, so a
 * dedicated server never loads it. It makes the client with this version's backends and the player's settings, ticks
 * it each client tick, registers the command, tells it of chunks arriving in the client level and leaving it, hands
 * the rest to this version's {@link FabricRendering}, which wires the game's render events to it, and offers the
 * client to the play tests' commands, which a development run with Blockpilot has. Block changes, which no Fabric
 * event hands the client, come through {@code mixin.ClientLevelMixin}.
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

    /** The client started, which the mixin hands block changes to; null until it has started. */
    private static LuminelClient started;

    @Override
    public void onInitializeClient() {
        FabricLoader loader = FabricLoader.getInstance();
        ClientConfig config = ClientConfig.load(loader.getConfigDir());
        ShapingSetting shaping = new ShapingSetting();
        Iris iris = new Iris(loader.isModLoaded(Iris.MOD_ID));
        LuminelClient client = new LuminelClient(Backends.make(shaping, FabricEntrypoint::modVersion, iris), shaping,
            iris, Sable.of(FabricEntrypoint::modVersion), config);
        FabricRendering.wire(client);
        PlayTests.offer(client, loader.isModLoaded(PlayTests.BLOCKPILOT));
        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> client.tick());
        ClientCommandRegistrationCallback.EVENT.register(
            (dispatcher, buildContext) -> LuminelCommand.register(dispatcher, client, FEEDBACK));
        ClientChunkEvents.CHUNK_LOAD.register((level, chunk) -> client.chunkArrived(chunk));
        ClientChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> client.chunkLeft(chunk));
        started = client;
    }

    /** Hands the client a block's new state as the client level changes it; called by the mixin. */
    public static void blockChanged(BlockPos pos, BlockState state) {
        if (started != null) {
            started.blockChanged(pos, state);
        }
    }

    /** Hands the client a section whose light the game has changed, by its section coordinates; called by a mixin. */
    public static void lightChanged(int sectionX, int sectionY, int sectionZ) {
        if (started != null) {
            started.lightChanged(sectionX, sectionY, sectionZ);
        }
    }

    /** Luminel's line on the debug screen, or null before the client has started; called by a mixin. */
    public static String debugScreenLine() {
        return started == null ? null : DebugReport.debugScreenLine(started);
    }

    /** The version of the mod with that id, as Fabric's loader has it, or null when it is not loaded. */
    private static String modVersion(String modId) {
        return FabricLoader.getInstance().getModContainer(modId)
            .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse(null);
    }
}

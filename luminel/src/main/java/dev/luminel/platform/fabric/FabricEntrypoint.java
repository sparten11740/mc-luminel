package dev.luminel.platform.fabric;

import dev.luminel.LuminelClient;
import dev.luminel.backend.Backends;
import dev.luminel.client.ClientConfig;
import dev.luminel.client.LuminelCommand;
import dev.luminel.compat.Iris;
import dev.luminel.compat.PlayTests;
import dev.luminel.render.ShapingSetting;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;

/**
 * Starts the library on Fabric, as fabric.mod.json's client entry point: the mod is marked for clients only, so a
 * dedicated server never loads it. It makes the client with this version's backends and the player's settings, ticks
 * it each client tick, registers the command, hands the rest to this version's {@link FabricRendering}, which wires
 * the game's render events to it, and offers the client to the play tests' commands, which a development run with
 * Blockpilot has.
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
        FabricLoader loader = FabricLoader.getInstance();
        ClientConfig config = ClientConfig.load(loader.getConfigDir());
        ShapingSetting shaping = new ShapingSetting();
        Iris iris = new Iris(loader.isModLoaded(Iris.MOD_ID));
        LuminelClient client = new LuminelClient(Backends.make(shaping, FabricEntrypoint::modVersion, iris), shaping,
            iris, config);
        FabricRendering.wire(client);
        PlayTests.offer(client, loader.isModLoaded(PlayTests.BLOCKPILOT));
        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> client.tick());
        ClientCommandRegistrationCallback.EVENT.register(
            (dispatcher, buildContext) -> LuminelCommand.register(dispatcher, client, FEEDBACK));
    }

    /** The version of the mod with that id, as Fabric's loader has it, or null when it is not loaded. */
    private static String modVersion(String modId) {
        return FabricLoader.getInstance().getModContainer(modId)
            .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse(null);
    }
}

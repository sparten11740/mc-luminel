package dev.luminel.platform.neoforge;

import dev.luminel.Luminel;
import dev.luminel.LuminelClient;
import dev.luminel.backend.Backends;
import dev.luminel.client.ClientConfig;
import dev.luminel.client.LuminelCommand;
import dev.luminel.compat.Iris;
import dev.luminel.compat.PlayTests;
import dev.luminel.render.ShapingSetting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Starts the library on NeoForge, on clients only: a server has no lights to draw and loads none of this. It makes the
 * client with this version's backends and the player's settings, ticks it each client tick, registers the command,
 * hands the rest to this version's {@link NeoForgeRendering}, which wires the game's render events to it, and offers
 * the client to the play tests' commands, which a development run with Blockpilot has.
 */
@Mod(value = Luminel.MOD_ID, dist = Dist.CLIENT)
public final class NeoForgeEntrypoint {
    /** How the command answers a NeoForge client command source. */
    private static final LuminelCommand.Feedback<CommandSourceStack> FEEDBACK = new LuminelCommand.Feedback<>() {
        @Override
        public void success(CommandSourceStack source, Component message) {
            source.sendSuccess(() -> message, false);
        }

        @Override
        public void failure(CommandSourceStack source, Component message) {
            source.sendFailure(message);
        }
    };

    private final LuminelClient client;

    public NeoForgeEntrypoint(IEventBus modBus) {
        ClientConfig config = ClientConfig.load(FMLPaths.CONFIGDIR.get());
        ShapingSetting shaping = new ShapingSetting();
        Iris iris = new Iris(ModList.get().isLoaded(Iris.MOD_ID));
        client = new LuminelClient(Backends.make(shaping, NeoForgeEntrypoint::modVersion, iris), shaping, iris,
            config);
        NeoForgeRendering.wire(modBus, client);
        PlayTests.offer(client, ModList.get().isLoaded(PlayTests.BLOCKPILOT));
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::registerCommands);
    }

    /** The version of the mod with that id, as NeoForge's mod list has it, or null when it is not loaded. */
    private static String modVersion(String modId) {
        return ModList.get().getModContainerById(modId).map(mod -> mod.getModInfo().getVersion().toString())
            .orElse(null);
    }

    private void tick(ClientTickEvent.Post event) {
        client.tick();
    }

    private void registerCommands(RegisterClientCommandsEvent event) {
        LuminelCommand.register(event.getDispatcher(), client, FEEDBACK);
    }
}

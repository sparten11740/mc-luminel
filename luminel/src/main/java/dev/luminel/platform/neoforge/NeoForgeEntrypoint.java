package dev.luminel.platform.neoforge;

import dev.luminel.Luminel;
import dev.luminel.LuminelClient;
import dev.luminel.client.LuminelCommand;
import dev.luminel.client.SettingsScreen;
//? if <26.2
import dev.luminel.render.Preparing;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;

/**
 * Starts the library on NeoForge, on clients only: it starts and ticks the client, registers the command, tells it of
 * chunks and gives the mod list its settings button; {@link NeoForgeRendering} wires the render events, and the mixins
 * hand over block and light changes.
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

    public NeoForgeEntrypoint(IEventBus modBus, ModContainer container) {
        client = LuminelClient.start(NeoForgeEntrypoint::modVersion, FMLPaths.CONFIGDIR.get());
        NeoForgeRendering.wire(modBus, client);
        //? if <26.2
        Preparing.tell(LoadingMeter::show);
        NeoForgeResources.wire(modBus, client.lightFiles(), client.depthLights().particleShaders());
        IConfigScreenFactory settings = (mod, from) -> new SettingsScreen(client, from);
        container.registerExtensionPoint(IConfigScreenFactory.class, settings);
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::registerCommands);
        NeoForge.EVENT_BUS.addListener(this::chunkArrived);
        NeoForge.EVENT_BUS.addListener(this::chunkLeft);
    }

    /** The version of the mod with that id, as NeoForge's mod list has it, or null when it is not loaded. */
    private static String modVersion(String modId) {
        return ModList.get().getModContainerById(modId).map(mod -> mod.getModInfo().getVersion().toString())
            .orElse(null);
    }

    private void tick(ClientTickEvent.Post event) {
        client.tick();
    }

    /** A chunk arriving in a level, which matters to the client only in the client level. */
    private void chunkArrived(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ClientLevel) {
            client.chunkArrived(event.getChunk());
        }
    }

    /** A chunk leaving a level, which matters to the client only in the client level. */
    private void chunkLeft(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) {
            client.chunkLeft(event.getChunk());
        }
    }

    private void registerCommands(RegisterClientCommandsEvent event) {
        LuminelCommand.register(event.getDispatcher(), client, FEEDBACK);
    }
}

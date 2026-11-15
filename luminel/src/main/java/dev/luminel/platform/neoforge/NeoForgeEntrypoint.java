package dev.luminel.platform.neoforge;

import dev.luminel.Luminel;
import dev.luminel.LuminelClient;
import dev.luminel.backend.Backends;
import dev.luminel.client.ClientConfig;
import dev.luminel.client.LuminelCommand;
import dev.luminel.compat.Iris;
import dev.luminel.compat.PlayTests;
import dev.luminel.compat.Sable;
import dev.luminel.render.ShapingSetting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;

/**
 * Starts the library on NeoForge, on clients only: a server has no lights to draw and loads none of this. It makes the
 * client with this version's backends and the player's settings, ticks it each client tick, registers the command,
 * tells it of chunks arriving in the client level and leaving it, hands the rest to this version's
 * {@link NeoForgeRendering}, which wires the game's render events to it, and offers the client to the play tests'
 * commands, which a development run with Blockpilot has. Block changes, which no NeoForge event hands the client,
 * come through {@code mixin.ClientLevelMixin}.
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

    /** The client started, which the mixin hands block changes to; null until it has started. */
    private static LuminelClient started;

    private final LuminelClient client;

    public NeoForgeEntrypoint(IEventBus modBus) {
        ClientConfig config = ClientConfig.load(FMLPaths.CONFIGDIR.get());
        ShapingSetting shaping = new ShapingSetting();
        Iris iris = new Iris(ModList.get().isLoaded(Iris.MOD_ID));
        client = new LuminelClient(Backends.make(shaping, NeoForgeEntrypoint::modVersion, iris), shaping, iris,
            Sable.of(NeoForgeEntrypoint::modVersion), config);
        NeoForgeRendering.wire(modBus, client);
        PlayTests.offer(client, ModList.get().isLoaded(PlayTests.BLOCKPILOT));
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::registerCommands);
        NeoForge.EVENT_BUS.addListener(this::chunkArrived);
        NeoForge.EVENT_BUS.addListener(this::chunkLeft);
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

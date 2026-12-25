package dev.luminel.platform.forge;

import dev.luminel.Luminel;
import dev.luminel.LuminelClient;
import dev.luminel.client.LuminelCommand;
import dev.luminel.client.SettingsScreen;
import dev.luminel.lightfiles.BuiltInPack;
import dev.luminel.render.LightShaderLoader;
import dev.luminel.render.Preparing;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.client.ConfigScreenHandler.ConfigScreenFactory;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.loading.FMLPaths;

/** Adapts the two Forge 47 event buses to the common client. Loaded only on the physical client. */
final class ForgeClient implements LuminelCommand.Feedback<CommandSourceStack> {
    private final LuminelClient client = LuminelClient.start(ForgeClient::modVersion, FMLPaths.CONFIGDIR.get());

    @SuppressWarnings("removal")
    ForgeClient(IEventBus modBus) {
        modBus.addListener(this::reload);
        modBus.addListener(ForgeClient::offerPack);
        ForgeRendering.wire(modBus, client);
        Preparing.tell(LoadingMeter::show);
        ModLoadingContext.get().registerExtensionPoint(ConfigScreenFactory.class,
            () -> new ConfigScreenFactory((minecraft, from) -> new SettingsScreen(client, from)));
        MinecraftForge.EVENT_BUS.addListener(this::tick);
        MinecraftForge.EVENT_BUS.addListener(this::load);
        MinecraftForge.EVENT_BUS.addListener(this::unload);
        MinecraftForge.EVENT_BUS.addListener(this::commands);
    }

    private static String modVersion(String id) {
        return ModList.get().getModContainerById(id).map(mod -> mod.getModInfo().getVersion().toString()).orElse(null);
    }

    private void tick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            client.tick();
        }
    }

    private void load(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ClientLevel) {
            client.chunkArrived(event.getChunk());
        }
    }

    private void unload(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) {
            client.chunkLeft(event.getChunk());
        }
    }

    private void commands(RegisterClientCommandsEvent event) {
        LuminelCommand.register(event.getDispatcher(), client, this);
    }

    @Override
    public void success(CommandSourceStack source, Component message) {
        source.sendSuccess(() -> message, false);
    }

    @Override
    public void failure(CommandSourceStack source, Component message) {
        source.sendFailure(message);
    }

    private void reload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new LightShaderLoader(ShaderInstance::new));
        event.registerReloadListener(client.lightFiles());
        event.registerReloadListener(client.depthLights().particleShaders());
    }

    private static void offerPack(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) {
            return;
        }
        var file = ModList.get().getModFileById(Luminel.MOD_ID).getFile();
        var root = file.findResource(BuiltInPack.FOLDER + BuiltInPack.NAME);
        Pack pack = Pack.readMetaAndCreate(Luminel.MOD_ID + ":" + BuiltInPack.NAME,
            Component.literal(BuiltInPack.TITLE), false, id -> new PathPackResources(id, root, true),
            event.getPackType(), Pack.Position.TOP, PackSource.BUILT_IN);
        if (pack != null) {
            event.addRepositorySource(accept -> accept.accept(pack));
        }
    }
}

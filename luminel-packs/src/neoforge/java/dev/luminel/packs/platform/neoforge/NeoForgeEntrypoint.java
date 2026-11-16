package dev.luminel.packs.platform.neoforge;

import dev.luminel.packs.LuminelPacks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLPaths;

/**
 * Starts Luminel for Shader Packs on NeoForge, on clients only, writing the patched copies; where Iris read its pack
 * too early, Iris loads it again once the client is set up ({@link LuminelPacks#reloadIris}).
 */
@Mod(value = LuminelPacks.MOD_ID, dist = Dist.CLIENT)
public final class NeoForgeEntrypoint {
    public NeoForgeEntrypoint(IEventBus modBus) {
        if (LuminelPacks.start(FMLPaths.GAMEDIR.get(), FMLPaths.CONFIGDIR.get(), ModList.get()::isLoaded)) {
            modBus.addListener(NeoForgeEntrypoint::reloadIris);
        }
    }

    private static void reloadIris(FMLClientSetupEvent event) {
        event.enqueueWork(LuminelPacks::reloadIris);
    }
}

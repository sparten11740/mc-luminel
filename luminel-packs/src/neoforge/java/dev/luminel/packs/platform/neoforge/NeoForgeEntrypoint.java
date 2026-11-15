package dev.luminel.packs.platform.neoforge;

import dev.luminel.packs.LuminelPacks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLPaths;

/**
 * Starts Luminel for Shader Packs on NeoForge, on clients only, as it is made: it writes the patched copies of the
 * packs it knows. NeoForge may start the game's renderer, where Iris reads its selected pack, before it makes any mod
 * (1.21.1's does), so when that pack is a copy written only now, Iris is asked to load it again once the client is set
 * up, on the render thread.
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

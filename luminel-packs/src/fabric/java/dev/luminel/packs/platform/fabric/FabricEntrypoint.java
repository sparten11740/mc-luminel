package dev.luminel.packs.platform.fabric;

import dev.luminel.packs.LuminelPacks;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Starts Luminel for Shader Packs on Fabric, as fabric.mod.json's client entry point: it writes the patched copies of
 * the packs it knows. Fabric starts client entry points before the game's renderer, where Iris reads its selected pack,
 * so a copy written now is there when Iris looks, and Iris never has to load it again.
 */
public final class FabricEntrypoint implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        FabricLoader loader = FabricLoader.getInstance();
        LuminelPacks.start(loader.getGameDir(), loader.getConfigDir(), loader::isModLoaded);
    }
}

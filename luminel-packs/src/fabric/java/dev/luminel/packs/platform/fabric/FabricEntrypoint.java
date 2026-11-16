package dev.luminel.packs.platform.fabric;

import dev.luminel.packs.LuminelPacks;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Starts Luminel for Shader Packs on Fabric, writing the patched copies; Fabric starts client entry points before the
 * renderer, where Iris reads its pack, so Iris never has to load it again.
 */
public final class FabricEntrypoint implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        FabricLoader loader = FabricLoader.getInstance();
        LuminelPacks.start(loader.getGameDir(), loader.getConfigDir(), loader::isModLoaded);
    }
}

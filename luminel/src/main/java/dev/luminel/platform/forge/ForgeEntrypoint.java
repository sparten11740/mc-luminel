package dev.luminel.platform.forge;

import dev.luminel.Luminel;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

/**
 * Forge constructs the mod on both sides. Only a client loads the shared event handlers. Takes no arguments, as
 * Forge before 47.3 and NeoForge 47.1 inject none.
 */
@Mod(Luminel.MOD_ID)
public final class ForgeEntrypoint {
    @SuppressWarnings("removal")
    public ForgeEntrypoint() {
        if (FMLEnvironment.dist.isClient()) {
            new ForgeClient(FMLJavaModLoadingContext.get().getModEventBus());
        }
    }
}

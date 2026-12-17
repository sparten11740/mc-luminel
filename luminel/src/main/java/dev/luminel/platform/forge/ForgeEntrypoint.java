package dev.luminel.platform.forge;

import dev.luminel.Luminel;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

/** Forge constructs the mod on both sides. Only a client loads the shared event handlers. */
@Mod(Luminel.MOD_ID)
public final class ForgeEntrypoint {
    public ForgeEntrypoint(FMLJavaModLoadingContext context) {
        if (FMLEnvironment.dist.isClient()) {
            new ForgeClient(context.getModEventBus());
        }
    }
}

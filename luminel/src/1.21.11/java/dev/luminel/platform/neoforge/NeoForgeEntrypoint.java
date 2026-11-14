package dev.luminel.platform.neoforge;

import dev.luminel.Luminel;
import dev.luminel.LuminelClient;
import dev.luminel.compat.Iris;
import dev.luminel.render.DepthLightRenderer;
import dev.luminel.render.ShapingSetting;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;

/**
 * Starts the library on NeoForge, on clients only: a server has no lights to draw and loads none of this. It makes the
 * client with this version's depth renderer and wires the game's events to it.
 */
@Mod(value = Luminel.MOD_ID, dist = Dist.CLIENT)
public final class NeoForgeEntrypoint {
    public NeoForgeEntrypoint(IEventBus modBus) {
        ShapingSetting shaping = new ShapingSetting();
        LuminelClient client = new LuminelClient(new DepthLightRenderer(shaping), shaping,
            new Iris(ModList.get().isLoaded(Iris.MOD_ID)));
        new NeoForgeClientPlatform(modBus, client);
    }
}

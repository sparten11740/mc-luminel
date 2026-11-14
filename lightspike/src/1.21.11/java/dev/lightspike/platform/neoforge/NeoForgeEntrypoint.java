package dev.lightspike.platform.neoforge;

import dev.lightspike.Lightspike;
import dev.lightspike.LightspikeClient;
import dev.lightspike.compat.Iris;
import dev.lightspike.render.DepthLightRenderer;
import dev.lightspike.render.ShapingSetting;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;

/**
 * Starts the library on NeoForge, on clients only: a server has no lights to draw and loads none of this. It makes the
 * client with this version's depth renderer and wires the game's events to it.
 */
@Mod(value = Lightspike.MOD_ID, dist = Dist.CLIENT)
public final class NeoForgeEntrypoint {
    public NeoForgeEntrypoint(IEventBus modBus) {
        ShapingSetting shaping = new ShapingSetting();
        LightspikeClient client = new LightspikeClient(new DepthLightRenderer(shaping), shaping,
            new Iris(ModList.get().isLoaded(Iris.MOD_ID)));
        new NeoForgeClientPlatform(modBus, client);
    }
}

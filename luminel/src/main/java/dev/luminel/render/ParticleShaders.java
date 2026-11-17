package dev.luminel.render;

import dev.luminel.Luminel;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
//? if >=1.21.11 {
import net.minecraft.resources.Identifier;
//?} else
/*import net.minecraft.resources.ResourceLocation;*/

/**
 * Whether the game's particle shaders are its own, as the resource packs in use leave them: Luminel's particle shader
 * takes their place only then, so a pack's own particle shader is never set aside. Read each time the game loads its
 * resources.
 */
public final class ParticleShaders implements ResourceManagerReloadListener {
    /** The pack the game's own resources come from. */
    private static final String GAME_PACK = "vanilla";
    /** The files of the game's particle shaders a resource pack may replace; 1.21.1's alone has the third. */
    private static final List<String> FILES = List.of("shaders/core/particle.vsh", "shaders/core/particle.fsh",
        "shaders/core/particle.json");

    private boolean own = true;

    /** Whether the particle shaders are the game's own, as last read; until read, taken to be. */
    public boolean own() {
        return own;
    }

    /** Reads the packs in use now and whenever the game loads its resources, for a loader registering it late. */
    public void start() {
        ResourceManager manager = Minecraft.getInstance().getResourceManager();
        if (manager instanceof ReloadableResourceManager reloaded) {
            reloaded.registerReloadListener(this);
        }
        onResourceManagerReload(manager);
    }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        boolean before = own;
        own = fromGame(file -> manager.getResource(id(file)).map(Resource::sourcePackId));
        if (before && !own) {
            Luminel.LOGGER.info("A resource pack in use replaces the game's particle shaders; Luminel leaves particles"
                + " to it, unlit by its lights");
        }
    }

    /** Whether each particle shader file found comes from the game's own pack, packOf naming the pack of each. */
    static boolean fromGame(Function<String, Optional<String>> packOf) {
        return FILES.stream().map(packOf).allMatch(pack -> pack.map(GAME_PACK::equals).orElse(true));
    }

    //? if >=1.21.11 {
    private static Identifier id(String file) {
        return Identifier.withDefaultNamespace(file);
    }
    //?} else {
    /*private static ResourceLocation id(String file) {
        return ResourceLocation.withDefaultNamespace(file);
    }
    *///?}
}

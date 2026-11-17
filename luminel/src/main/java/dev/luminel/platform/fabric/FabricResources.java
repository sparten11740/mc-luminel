package dev.luminel.platform.fabric;

import dev.luminel.Luminel;
import dev.luminel.lightfiles.LightFileLoader;
import dev.luminel.lightfiles.BuiltInPack;
import dev.luminel.render.ParticleShaders;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
//? if >=1.21.11 {
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
//?} else {
/*import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.ResourcePackActivationType;
*///?}
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
//? if >=1.21.11 {
import net.minecraft.resources.Identifier;
//?} else
/*import net.minecraft.resources.ResourceLocation;*/

/**
 * Fabric's wiring of the game's resources: the packs' light files and whose particle shaders are in use read once the
 * client has started and on every reload, and Luminel's built-in resource pack ({@link BuiltInPack}) offered to the
 * player, off until they turn it on.
 */
final class FabricResources {
    private FabricResources() {
    }

    static void wire(LightFileLoader lightFiles, ParticleShaders particleShaders) {
        ClientLifecycleEvents.CLIENT_STARTED.register(minecraft -> readFromNow(minecraft, lightFiles));
        ClientLifecycleEvents.CLIENT_STARTED.register(minecraft -> readFromNow(minecraft, particleShaders));
        ModContainer luminel = FabricLoader.getInstance().getModContainer(Luminel.MOD_ID).orElseThrow();
        Component title = Component.literal(BuiltInPack.TITLE);
        //? if >=1.21.11 {
        ResourceLoader.registerBuiltinPack(Identifier.fromNamespaceAndPath(Luminel.MOD_ID, BuiltInPack.NAME), luminel,
            title, PackActivationType.NORMAL);
        //?} else {
        /*ResourceManagerHelper.registerBuiltinResourcePack(
            ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID, BuiltInPack.NAME), luminel, title,
            ResourcePackActivationType.NORMAL);
        *///?}
    }

    /** Has a listener read the packs in use now and again whenever the game loads its resources. */
    private static void readFromNow(Minecraft minecraft, ResourceManagerReloadListener listener) {
        ResourceManager manager = minecraft.getResourceManager();
        if (manager instanceof ReloadableResourceManager reloaded) {
            reloaded.registerReloadListener(listener);
        }
        listener.onResourceManagerReload(manager);
    }
}

package dev.luminel.platform.neoforge;

import dev.luminel.Luminel;
import dev.luminel.lightfiles.LightFileLoader;
import dev.luminel.lightfiles.BuiltInPack;
import net.minecraft.network.chat.Component;
//? if >=1.21.11 {
import net.minecraft.resources.Identifier;
//?} else
/*import net.minecraft.resources.ResourceLocation;*/
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.bus.api.IEventBus;
//? if >=1.21.11 {
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
//?} else
/*import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;*/
import net.neoforged.neoforge.event.AddPackFindersEvent;

/**
 * NeoForge's wiring of the game's resources: the packs' block lights read whenever the game loads its resources, and
 * Luminel's built-in resource pack ({@link BuiltInPack}) offered to the player, off until they turn it on.
 */
final class NeoForgeResources {
    private NeoForgeResources() {
    }

    static void wire(IEventBus modBus, LightFileLoader blockLights) {
        modBus.addListener(NeoForgeResources::offerPack);
        //? if >=1.21.11 {
        modBus.addListener((AddClientReloadListenersEvent event) -> event.addListener(
            Identifier.fromNamespaceAndPath(Luminel.MOD_ID, LightFileLoader.NAME), blockLights));
        //?} else
        /*modBus.addListener((RegisterClientReloadListenersEvent event) -> event.registerReloadListener(blockLights));*/
    }

    private static void offerPack(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) {
            return;
        }
        String folder = BuiltInPack.FOLDER + BuiltInPack.NAME;
        //? if >=1.21.11 {
        Identifier pack = Identifier.fromNamespaceAndPath(Luminel.MOD_ID, folder);
        //?} else
        /*ResourceLocation pack = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID, folder);*/
        event.addPackFinders(pack, PackType.CLIENT_RESOURCES, Component.literal(BuiltInPack.TITLE),
            PackSource.BUILT_IN, false, Pack.Position.TOP);
    }
}

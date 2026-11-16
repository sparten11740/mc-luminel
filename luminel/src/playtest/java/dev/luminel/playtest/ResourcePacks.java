package dev.luminel.playtest;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.repository.PackRepository;

/**
 * The game's resource packs as a script turns them on and off, as the player does on the resource pack screen: a pack
 * by any part of its id, Luminel's built-in pack or one a script wrote into the run folder's {@code resourcepacks}.
 */
final class ResourcePacks {
    private ResourcePacks() {
    }

    /**
     * Turns the packs whose id holds {@code part} on or off and has the game load its resources again if that changed
     * anything; the ids of the packs in use then, or null where no pack's id holds it.
     */
    static List<String> turn(String part, boolean on) {
        Minecraft minecraft = Minecraft.getInstance();
        PackRepository packs = minecraft.getResourcePackRepository();
        packs.reload();
        List<String> named = packs.getAvailableIds().stream().filter(id -> id.contains(part)).toList();
        if (named.isEmpty()) {
            return null;
        }
        boolean changed = false;
        for (String id : named) {
            changed |= on ? packs.addPack(id) : packs.removePack(id);
        }
        if (changed) {
            minecraft.options.updateResourcePacks(packs);
        }
        return List.copyOf(packs.getSelectedIds());
    }

    /** Has the game load its resources again, as F3+T does. */
    static void reload() {
        Minecraft.getInstance().reloadResourcePacks();
    }
}

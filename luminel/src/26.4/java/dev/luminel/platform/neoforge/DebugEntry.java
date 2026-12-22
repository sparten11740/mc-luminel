package dev.luminel.platform.neoforge;

import dev.luminel.LuminelClient;
import dev.luminel.client.DebugReport;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.gui.components.debug.DebugGroup;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.client.gui.components.debug.DebugScreenEntryStatus;
import net.minecraft.client.gui.components.debug.DebugScreenProfile;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.AppendDebugScreenProfilesEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/** NeoForge 26.4 registers debug entries separately from the profiles that display them. */
final class DebugEntry {
    private DebugEntry() {
    }

    static void register(IEventBus bus, Identifier id, LuminelClient client) {
        var key = ResourceKey.create(ClientRegistries.DEBUG_SCREEN_ENTRY, id);
        DebugGroup group = DebugGroup.Builder.titleless().build();
        bus.addListener((RegisterEvent event) -> event.register(ClientRegistries.DEBUG_SCREEN_ENTRY, id,
            () -> (display, level, chunk, server) -> addLine(display, group, client)));
        bus.addListener((AppendDebugScreenProfilesEvent event) ->
            event.includeInProfile(key, DebugScreenProfile.DEFAULT, DebugScreenEntryStatus.IN_OVERLAY));
    }

    /** Shows Luminel's line in its group, unless the player's settings hide it. */
    private static void addLine(DebugScreenDisplayer display, DebugGroup group, LuminelClient client) {
        String line = DebugReport.debugScreenLine(client);
        if (line != null) {
            display.addToGroup(group, line);
        }
    }
}

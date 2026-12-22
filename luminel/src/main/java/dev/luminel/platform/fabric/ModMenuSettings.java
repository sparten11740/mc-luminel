package dev.luminel.platform.fabric;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.luminel.StartedClient;

/** Gives Mod Menu's list a settings button for Luminel. Only Mod Menu loads it, so players may go without that mod. */
public final class ModMenuSettings implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return StartedClient::settingsScreen;
    }
}

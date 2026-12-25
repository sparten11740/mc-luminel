package dev.luminel;

import dev.luminel.client.DebugReport;
import dev.luminel.client.SettingsScreen;
import java.util.List;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The client once a loader's entry point has started it, for the loaders' mixins and Mod Menu, which are called with no
 * client to hand: each call does nothing before then. The terrain's builds may be handed from the game's workers.
 */
public final class StartedClient {
    private static volatile LuminelClient client;

    private StartedClient() {
    }

    static void started(LuminelClient started) {
        client = started;
    }

    /** Hands the client a block's new state as the client level changes it, with its state before. */
    public static void blockChanged(BlockPos pos, BlockState before, BlockState state) {
        LuminelClient started = client;
        if (started != null) {
            started.blockChanged(pos, before, state);
        }
    }

    /** Hands the client a section of the terrain the game begins to build again, by its section coordinates. */
    public static void terrainBuilding(int sectionX, int sectionY, int sectionZ) {
        LuminelClient started = client;
        if (started != null) {
            started.terrainBuilding(sectionX, sectionY, sectionZ);
        }
    }

    /** Hands the client a section whose built mesh the game swaps in, drawn from then on, by section coordinates. */
    public static void terrainShown(int sectionX, int sectionY, int sectionZ) {
        LuminelClient started = client;
        if (started != null) {
            started.terrainShown(sectionX, sectionY, sectionZ);
        }
    }

    /** Hands the client a section whose light the game has changed, by its section coordinates. */
    public static void lightChanged(int sectionX, int sectionY, int sectionZ) {
        if (client != null) {
            client.lightChanged(sectionX, sectionY, sectionZ);
        }
    }

    /** Hands the client the moment just before the translucent terrain is drawn. */
    public static void beforeTranslucents() {
        if (client != null) {
            client.beforeTranslucents();
        }
    }

    /** Hands the client the moment the translucent terrain is drawn. */
    public static void afterTranslucents() {
        if (client != null) {
            client.afterTranslucents();
        }
    }

    /** Whether the client is to be handed the moment before what the game draws on top of everything. */
    public static boolean drawsInAir() {
        return client != null && client.drawsInAir();
    }

    /** Hands the client that moment, the level's depth still whole. */
    public static void beforeOnTop() {
        if (client != null) {
            client.beforeOnTop();
        }
    }

    /** The settings screen, going back to {@code from}, or null before the client has started. */
    public static Screen settingsScreen(Screen from) {
        return client == null ? null : new SettingsScreen(client, from);
    }

    /** Luminel's line on the debug screen, or null before the client has started or where the settings hide it. */
    public static String debugScreenLine() {
        return client == null ? null : DebugReport.debugScreenLine(client);
    }

    /** The same cut into short lines ({@link DebugReport#debugScreenLines}), or null as the line is. */
    public static List<String> debugScreenLines() {
        return client == null ? null : DebugReport.debugScreenLines(client);
    }
}

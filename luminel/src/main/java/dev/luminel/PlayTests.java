package dev.luminel;

import dev.luminel.compat.InstalledMods;

/**
 * Hands the client to the play tests' commands for Blockpilot, which tools/playtest.mjs drives the dev client with.
 * They live in a source set the jar never holds (src/playtest), so they are found by name.
 */
final class PlayTests {
    /** Blockpilot's mod id. */
    private static final String BLOCKPILOT = "blockpilot";
    /** The play tests' commands, in development runs only. */
    private static final String COMMANDS = "dev.luminel.playtest.PlayTestCommands";

    private PlayTests() {
    }

    /** Hands the client to the play tests' commands as it starts, where Blockpilot is loaded and they are there. */
    static void offer(LuminelClient client, InstalledMods mods) {
        if (!mods.loaded(BLOCKPILOT)) {
            return;
        }
        try {
            Class.forName(COMMANDS).getMethod("register", LuminelClient.class).invoke(null, client);
        } catch (ClassNotFoundException e) {
            Luminel.LOGGER.info("Blockpilot is loaded, but the play tests' commands are only in development runs");
        } catch (ReflectiveOperationException | LinkageError e) {
            Luminel.LOGGER.warn("Blockpilot did not take the play tests' commands", e);
        }
    }
}

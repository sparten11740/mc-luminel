package dev.luminel;

import dev.luminel.compat.InstalledMods;

/**
 * The play tests' way in: Blockpilot (github.com/sparten11740/mc-blockpilot), the client mod tools/playtest.mjs drives
 * the dev client with, takes commands of Luminel's own for placing lights and reading what is drawn. Those commands
 * are built in a source set of their own (src/playtest) that joins the dev client's run but never the library's jar,
 * so they are found by name, and only looked for when Blockpilot is loaded; an installed jar has none, and goes on
 * without them.
 */
final class PlayTests {
    /** Blockpilot's mod id, by which the loader says whether it is there. */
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

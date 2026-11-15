package dev.luminel.compat;

import dev.luminel.Luminel;
import dev.luminel.LuminelClient;

/**
 * The play tests' way in: Blockpilot (github.com/sparten11740/mc-blockpilot), the client mod tools/playtest.mjs drives
 * the dev client with, takes commands of Luminel's own for placing lights and reading what is drawn. Those commands
 * are built in a source set of their own (src/playtest) that joins the dev client's run but never the library's jar,
 * so they are found by name, and only looked for when Blockpilot is loaded; an installed jar has none, and goes on
 * without them.
 */
public final class PlayTests {
    /** Blockpilot's mod id, by which each loader's entry point asks whether it is there. */
    public static final String BLOCKPILOT = "blockpilot";
    /** The play tests' commands, in development runs only. */
    private static final String COMMANDS = "dev.luminel.playtest.PlayTestCommands";

    private PlayTests() {
    }

    /**
     * Hands the client to the play tests' commands while the mod loads, when {@code blockpilotLoaded} says the loader
     * has Blockpilot and the commands are there to take it.
     */
    public static void offer(LuminelClient client, boolean blockpilotLoaded) {
        if (!blockpilotLoaded) {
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

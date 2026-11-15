package dev.luminel.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The player's settings in config/luminel.json: written with their defaults where there is no file, the backend
 * named put first, and "auto", a missing setting or one that cannot be read leaving the pick to the version's order;
 * the surface term switched by true or false, and each setting missing or unreadable falling back on its own.
 */
class ClientConfigTest {
    @TempDir
    Path folder;

    @Test
    void withoutAFileTheDefaultsAreWrittenAndRead() throws IOException {
        ClientConfig config = ClientConfig.load(folder);
        assertEquals(ClientConfig.DEFAULTS, config);
        String written = Files.readString(folder.resolve("luminel.json"));
        assertTrue(written.contains("\"backend\": \"auto\""));
        assertTrue(written.contains("\"surfaceColour\": " + ClientConfig.DEFAULTS.surfaceColour()));
    }

    @Test
    void theSurfaceTermIsSwitchedByTrueOrFalse() {
        assertFalse(read("{\"surfaceColour\": false}").surfaceColour());
        assertTrue(read("{\"surfaceColour\": true}").surfaceColour());
    }

    @Test
    void eachSettingFallsBackOnItsOwn() {
        assertEquals(new ClientConfig("veil", ClientConfig.DEFAULTS.surfaceColour()), read("{\"backend\": \"veil\"}"));
        assertEquals(new ClientConfig(ClientConfig.AUTO, false),
            read("{\"backend\": {\"veil\": true}, \"surfaceColour\": false}"));
        assertEquals(ClientConfig.DEFAULTS.surfaceColour(), read("{\"surfaceColour\": \"no\"}").surfaceColour());
        assertEquals(ClientConfig.DEFAULTS.surfaceColour(), read("{\"surfaceColour\": 0}").surfaceColour());
    }

    @Test
    void aBackendNamedIsPutFirstWhateverItsCase() throws IOException {
        Files.writeString(folder.resolve("luminel.json"), "{\"backend\": \" Veil \"}");
        assertEquals("veil", ClientConfig.load(folder).preferredBackend());
    }

    @Test
    void autoMissingOrUnreadableLeavesTheVersionsOrder() {
        assertNull(read("{\"backend\": \"auto\"}").preferredBackend());
        assertNull(read("{}").preferredBackend());
        assertNull(read("{\"backend\": {\"veil\": true}}").preferredBackend());
    }

    @Test
    void aFileThatIsNoJsonLoadsTheDefaults() throws IOException {
        Files.writeString(folder.resolve("luminel.json"), "backend = veil");
        assertEquals(ClientConfig.DEFAULTS, ClientConfig.load(folder));
    }

    private static ClientConfig read(String json) {
        return ClientConfig.read(JsonParser.parseString(json).getAsJsonObject());
    }
}

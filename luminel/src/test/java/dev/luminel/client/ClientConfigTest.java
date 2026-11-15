package dev.luminel.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
 * named put first, and "auto", a missing setting or one that cannot be read leaving the pick to the version's order.
 */
class ClientConfigTest {
    @TempDir
    Path folder;

    @Test
    void withoutAFileTheDefaultsAreWrittenAndRead() throws IOException {
        ClientConfig config = ClientConfig.load(folder);
        assertEquals(ClientConfig.DEFAULTS, config);
        assertTrue(Files.readString(folder.resolve("luminel.json")).contains("\"backend\": \"auto\""));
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

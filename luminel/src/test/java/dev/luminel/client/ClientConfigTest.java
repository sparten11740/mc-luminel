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
 * the lights left out under shader packs unless the file says true; shadows on unless it says false; and a file from
 * an earlier version, still holding the surface term it tried or without the shader-pack or shadows setting, loading
 * as if it did not.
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
        assertTrue(written.contains("\"drawUnderShaderPacks\": false"));
        assertTrue(written.contains("\"shadows\": true"));
        assertFalse(written.contains("surfaceColour"), "the surface term is no longer a setting");
    }

    @Test
    void aFileStillHoldingTheSurfaceTermLoadsAsIfItDidNot() throws IOException {
        Files.writeString(folder.resolve("luminel.json"), "{\"backend\": \"veil\", \"surfaceColour\": true}");
        assertEquals(new ClientConfig("veil", false, true), ClientConfig.load(folder));
        Files.writeString(folder.resolve("luminel.json"), "{\"backend\": \"auto\", \"surfaceColour\": false}");
        assertEquals(ClientConfig.DEFAULTS, ClientConfig.load(folder));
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
    void theLightsAreDrawnUnderShaderPacksOnlyWhenTheFileSaysTrue() {
        assertTrue(read("{\"drawUnderShaderPacks\": true}").drawUnderShaderPacks());
        assertFalse(read("{\"drawUnderShaderPacks\": false}").drawUnderShaderPacks());
        assertFalse(read("{\"backend\": \"auto\"}").drawUnderShaderPacks());
        assertFalse(read("{\"drawUnderShaderPacks\": \"yes\"}").drawUnderShaderPacks());
        assertFalse(read("{\"drawUnderShaderPacks\": [true]}").drawUnderShaderPacks());
    }

    @Test
    void shadowsAreOnUnlessTheFileSaysFalse() {
        assertFalse(read("{\"shadows\": false}").shadows());
        assertTrue(read("{\"shadows\": true}").shadows());
        assertTrue(read("{\"backend\": \"auto\", \"drawUnderShaderPacks\": true}").shadows());
        assertTrue(read("{\"shadows\": \"off\"}").shadows());
        assertTrue(read("{\"shadows\": 0}").shadows());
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

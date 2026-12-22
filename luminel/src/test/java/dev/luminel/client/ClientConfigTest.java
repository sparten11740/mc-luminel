package dev.luminel.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import dev.luminel.render.HalfResolution;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The player's settings in config/luminel.json: defaults written where there is no file; the backend named put first,
 * "auto" or anything unreadable leaving the version's order; lights under shader packs only if true, shadows and lit
 * translucents unless false, fewer lights only if given, half the resolution as auto, on or off, full-bright marks
 * kept and the debug screen's line shown unless false; and an older file, with settings since dropped or added,
 * loading as if current.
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
        assertTrue(written.contains("\"translucents\": true"));
        assertTrue(written.contains("\"maxLights\": \"auto\""));
        assertTrue(written.contains("\"halfResolution\": \"auto\""));
        assertTrue(written.contains("\"fullBright\": true"));
        assertTrue(written.contains("\"debugLine\": true"));
        assertFalse(written.contains("surfaceColor"), "the surface term is no longer a setting");
    }

    @Test
    void aFileStillHoldingTheSurfaceTermLoadsAsIfItDidNot() throws IOException {
        Files.writeString(folder.resolve("luminel.json"), "{\"backend\": \"veil\", \"surfaceColor\": true}");
        assertEquals(new ClientConfig("veil", false, true, true, ClientConfig.BACKENDS_CAP, HalfResolution.AUTO, true,
            true), ClientConfig.load(folder));
        Files.writeString(folder.resolve("luminel.json"), "{\"backend\": \"auto\", \"surfaceColor\": false}");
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
    void translucentsAreLitUnlessTheFileSaysFalse() {
        assertFalse(read("{\"translucents\": false}").translucents());
        assertTrue(read("{\"translucents\": true}").translucents());
        assertTrue(read("{\"shadows\": false}").translucents());
        assertTrue(read("{\"translucents\": \"off\"}").translucents());
        assertTrue(read("{\"translucents\": 0}").translucents());
    }

    @Test
    void marksFullBrightAreKeptUnlessTheFileSaysFalse() {
        assertFalse(read("{\"fullBright\": false}").fullBright());
        assertTrue(read("{\"fullBright\": true}").fullBright());
        assertTrue(read("{\"backend\": \"auto\"}").fullBright(), "a file from before the setting");
        assertTrue(read("{\"fullBright\": \"off\"}").fullBright());
    }

    @Test
    void aFileThatIsNoJsonLoadsTheDefaults() throws IOException {
        Files.writeString(folder.resolve("luminel.json"), "backend = veil");
        assertEquals(ClientConfig.DEFAULTS, ClientConfig.load(folder));
    }

    @Test
    void asManyLightsAreDrawnAsTheBackendTakesUnlessTheFileGivesFewer() {
        assertEquals(64, read("{\"maxLights\": 64}").maxLights(256));
        assertEquals(16, read("{\"maxLights\": 64}").maxLights(16), "never more than the backend takes");
        assertEquals(256, read("{\"maxLights\": \"Auto\"}").maxLights(256));
        assertEquals(256, read("{\"backend\": \"auto\"}").maxLights(256));
        assertEquals(1, read("{\"maxLights\": 1}").maxLights(256));
    }

    @Test
    void aMaxLightsThatIsNoWholeNumberFromOneDrawsAsManyAsTheBackendTakes() {
        for (String given : new String[] {"0", "-5", "12.5", "\"lots\"", "true", "[64]", "null"}) {
            assertEquals(256, read("{\"maxLights\": " + given + "}").maxLights(256), given);
        }
    }

    @Test
    void halfTheResolutionIsAutoOnOrOffWhateverItsCase() {
        assertEquals(HalfResolution.ON, read("{\"halfResolution\": \"on\"}").halfResolution());
        assertEquals(HalfResolution.OFF, read("{\"halfResolution\": \" OFF \"}").halfResolution());
        assertEquals(HalfResolution.AUTO, read("{\"halfResolution\": \"Auto\"}").halfResolution());
        assertEquals(HalfResolution.AUTO, read("{\"backend\": \"auto\"}").halfResolution());
    }

    @Test
    void aHalfResolutionThatIsNoneOfThemIsAuto() {
        for (String given : new String[] {"\"half\"", "true", "1", "[\"on\"]", "null"}) {
            assertEquals(HalfResolution.AUTO, read("{\"halfResolution\": " + given + "}").halfResolution(), given);
        }
    }

    @Test
    void theDebugScreensLineIsShownUnlessTheFileSaysFalse() {
        assertFalse(read("{\"debugLine\": false}").debugLine());
        assertTrue(read("{\"debugLine\": true}").debugLine());
        assertTrue(read("{}").debugLine());
        assertTrue(read("{\"debugLine\": \"off\"}").debugLine());
    }

    @Test
    void savingTheDebugLineKeepsTheFilesOtherSettings() throws IOException {
        Files.writeString(folder.resolve("luminel.json"), "{\"backend\": \"veil\", \"shadows\": false}");
        ClientConfig.saveDebugLine(folder, false);
        ClientConfig saved = ClientConfig.load(folder);
        assertFalse(saved.debugLine());
        assertEquals("veil", saved.preferredBackend());
        assertFalse(saved.shadows());
    }

    @Test
    void savingTheDebugLineWithoutAFileWritesTheDefaultsBeside() throws IOException {
        ClientConfig.saveDebugLine(folder.resolve("config"), false);
        ClientConfig saved = ClientConfig.load(folder.resolve("config"));
        assertFalse(saved.debugLine());
        assertTrue(saved.shadows());
    }

    @Test
    void savingTheDebugLineKeepsAKeyThatIsNoSettingAndCanTurnItBackOn() throws IOException {
        Files.writeString(folder.resolve("luminel.json"), "{\"debugLine\": false, \"surfaceColor\": \"it's\"}");
        ClientConfig.saveDebugLine(folder, true);
        assertTrue(ClientConfig.load(folder).debugLine());
        assertTrue(Files.readString(folder.resolve("luminel.json")).contains("\"surfaceColor\": \"it's\""));
        assertFalse(Files.exists(folder.resolve("luminel.json.tmp")));
    }

    @Test
    void aFileThatIsNoObjectOrNoJsonIsNotWrittenOver() throws IOException {
        for (String held : new String[] {"[1, 2]", "", "{\"backend\":"}) {
            Files.writeString(folder.resolve("luminel.json"), held);
            assertThrows(IOException.class, () -> ClientConfig.saveDebugLine(folder, false), held);
            assertEquals(held, Files.readString(folder.resolve("luminel.json")), held);
        }
    }

    private static ClientConfig read(String json) {
        return ClientConfig.read(JsonParser.parseString(json).getAsJsonObject());
    }
}

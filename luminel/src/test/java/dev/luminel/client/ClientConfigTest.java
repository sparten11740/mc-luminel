package dev.luminel.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import dev.luminel.render.LightDetail;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The player's settings in config/luminel.json: defaults written where there is no file; the backend named put first,
 * "auto" or anything unreadable leaving the version's order; lights under shader packs only if true, shadows and lit
 * translucents unless false, fewer lights only if given, the light detail by its word, or by the setting it replaced,
 * full-bright marks kept and the debug screen's line shown unless false; and an older file, with settings since
 * dropped or added, loading as if current.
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
        assertTrue(written.contains("\"beams\": true"));
        assertTrue(written.contains("\"maxLights\": \"auto\""));
        assertTrue(written.contains("\"lightDetail\": \"auto\""));
        assertFalse(written.contains("halfResolution"), "replaced by the light detail");
        assertTrue(written.contains("\"fullBright\": true"));
        assertTrue(written.contains("\"debugLine\": true"));
        assertFalse(written.contains("surfaceColor"), "the surface term is no longer a setting");
    }

    @Test
    void aFileStillHoldingTheSurfaceTermLoadsAsIfItDidNot() throws IOException {
        Files.writeString(folder.resolve("luminel.json"), "{\"backend\": \"veil\", \"surfaceColor\": true}");
        assertEquals(new ClientConfig("veil", false, true, true, true, ClientConfig.BACKENDS_CAP, LightDetail.AUTO,
            true, true), ClientConfig.load(folder));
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
    void beamsAreDrawnUnlessTheFileSaysFalse() {
        assertFalse(read("{\"beams\": false}").beams());
        assertTrue(read("{\"translucents\": false}").beams());
        assertTrue(read("{\"beams\": \"off\"}").beams());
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
        assertEquals(64, read("{\"maxLights\": 64}").maxLights());
        assertEquals(ClientConfig.BACKENDS_CAP, read("{\"maxLights\": \"Auto\"}").maxLights());
        assertEquals(ClientConfig.BACKENDS_CAP, read("{\"backend\": \"auto\"}").maxLights());
        assertEquals(1, read("{\"maxLights\": 1}").maxLights());
    }

    @Test
    void aMaxLightsThatIsNoWholeNumberFromOneDrawsAsManyAsTheBackendTakes() {
        for (String given : new String[] {"0", "-5", "12.5", "\"lots\"", "true", "[64]", "null"}) {
            assertEquals(ClientConfig.BACKENDS_CAP, read("{\"maxLights\": " + given + "}").maxLights(), given);
        }
    }

    @Test
    void theLightDetailIsOneOfItsWordsWhateverItsCase() {
        for (LightDetail detail : LightDetail.values()) {
            assertEquals(detail, read("{\"lightDetail\": \"" + detail.word() + "\"}").lightDetail());
        }
        assertEquals(LightDetail.THIRD, read("{\"lightDetail\": \" Third \"}").lightDetail());
        assertEquals(LightDetail.AUTO, read("{\"backend\": \"auto\"}").lightDetail());
    }

    @Test
    void aLightDetailThatIsNoneOfThemIsAuto() {
        for (String given : new String[] {"\"on\"", "\"off\"", "\"\"", "true", "3", "[\"half\"]", "null"}) {
            assertEquals(LightDetail.AUTO, read("{\"lightDetail\": " + given + "}").lightDetail(), given);
        }
    }

    @Test
    void aFileWithOnlyHalfResolutionKeepsItsMeaning() {
        assertEquals(LightDetail.AUTO, read("{\"halfResolution\": \"Auto\"}").lightDetail());
        assertEquals(LightDetail.HALF, read("{\"halfResolution\": \"on\"}").lightDetail(), "every 2nd pixel, held");
        assertEquals(LightDetail.FULL, read("{\"halfResolution\": \" OFF \"}").lightDetail());
        for (String given : new String[] {"\"half\"", "true", "1", "[\"on\"]", "null"}) {
            assertEquals(LightDetail.AUTO, read("{\"halfResolution\": " + given + "}").lightDetail(), given);
        }
    }

    @Test
    void theLightDetailGoesBeforeTheSettingItReplaced() {
        assertEquals(LightDetail.QUARTER,
            read("{\"halfResolution\": \"off\", \"lightDetail\": \"quarter\"}").lightDetail());
    }

    @Test
    void theDebugScreensLineIsShownUnlessTheFileSaysFalse() {
        assertFalse(read("{\"debugLine\": false}").debugLine());
        assertTrue(read("{\"debugLine\": true}").debugLine());
        assertTrue(read("{}").debugLine());
        assertTrue(read("{\"debugLine\": \"off\"}").debugLine());
    }

    @Test
    void savingSettingsKeepsTheRestOfTheFile() throws IOException {
        Files.writeString(folder.resolve("luminel.json"),
            "{\"backend\": \"veil\", \"shadows\": true, \"surfaceColor\": \"it's\", \"maxLights\": 100}");
        ClientConfig.save(folder, Map.of("shadows", new JsonPrimitive(false), "debugLine", new JsonPrimitive(false)));
        ClientConfig saved = ClientConfig.load(folder);
        assertFalse(saved.shadows());
        assertFalse(saved.debugLine());
        assertEquals("veil", saved.preferredBackend());
        assertEquals(100, saved.maxLights());
        assertTrue(Files.readString(folder.resolve("luminel.json")).contains("\"surfaceColor\": \"it's\""));
        assertFalse(Files.exists(folder.resolve("luminel.json.tmp")));
    }

    @Test
    void savingWithoutAFileWritesTheDefaultsBeside() throws IOException {
        ClientConfig.save(folder.resolve("config"), Map.of("debugLine", new JsonPrimitive(false)));
        ClientConfig saved = ClientConfig.load(folder.resolve("config"));
        assertFalse(saved.debugLine());
        assertTrue(saved.shadows());
    }

    @Test
    void aFileThatIsNoObjectOrNoJsonIsNotWrittenOver() throws IOException {
        for (String held : new String[] {"[1, 2]", "", "{\"backend\":"}) {
            Files.writeString(folder.resolve("luminel.json"), held);
            assertThrows(ClientConfig.BrokenFile.class,
                () -> ClientConfig.save(folder, Map.of("debugLine", new JsonPrimitive(false))), held);
            assertEquals(held, Files.readString(folder.resolve("luminel.json")), held);
        }
    }

    @Test
    void whereTheFolderTakesNoFileTheOldFileStaysAndNoCopyIsLeft() throws IOException {
        Path file = folder.resolve("luminel.json");
        Files.writeString(file, "{\"shadows\": true}");
        assumeTrue(folder.toFile().setWritable(false), "Windows makes no folder read-only");
        try {
            assumeFalse(Files.isWritable(folder), "this user may write anywhere");
            IOException refused = assertThrows(IOException.class,
                () -> ClientConfig.save(folder, Map.of("shadows", new JsonPrimitive(false))));
            assertFalse(refused instanceof ClientConfig.BrokenFile, "the file itself is fine");
        } finally {
            folder.toFile().setWritable(true);
        }
        assertEquals("{\"shadows\": true}", Files.readString(file));
        assertFalse(Files.exists(folder.resolve("luminel.json.tmp")));
    }

    private static ClientConfig read(String json) {
        return ClientConfig.read(JsonParser.parseString(json).getAsJsonObject());
    }
}

package dev.luminel.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The settings screen's list: every setting, group and choice named in the language file and every setting explained
 * there; the slider's numbers rising to as many as the renderer takes, a number from the file among them; the renderers
 * offered; and a reset putting every default into the file, whatever else it holds.
 */
class SettingsTest {
    /** Our renderer's cap. */
    private static final int CAP = 256;
    private static JsonObject texts;

    @TempDir
    Path folder;

    @BeforeAll
    static void readTexts() throws IOException {
        try (InputStream file = SettingsTest.class.getResourceAsStream("/assets/luminel/lang/en_us.json")) {
            texts = JsonParser.parseReader(new InputStreamReader(file, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    @Test
    void everySettingAndGroupIsNamedAndEverySettingExplained() {
        for (Settings.Group group : Settings.GROUPS) {
            assertTold(group.key());
        }
        for (Setting<?> setting : Settings.all()) {
            assertTold(setting.key());
            assertTold(setting.tooltip());
        }
        for (String text : List.of("title", "reset", "brokenFile", "notWritten", "oursOnly")) {
            assertTold(Setting.TEXTS + text);
        }
    }

    @Test
    void everyDefaultAndEveryRendererIsNamed() {
        Settings.all().forEach(setting -> assertLabeled(defaultLabel(setting)));
        for (String id : List.of("auto", "depth", "veil", "shaderpack", "none")) {
            assertLabeled(Settings.rendererLabel(id));
        }
    }

    @Test
    void theSliderRisesToAsManyLightsAsTheRendererTakes() {
        List<Integer> steps = Settings.lightSteps(ClientConfig.BACKENDS_CAP, CAP);
        assertEquals(List.of(8, 16, 24, 32, 48, 64, 96, 128, 192, ClientConfig.BACKENDS_CAP), steps);
        assertEquals(List.of(8, 16, 24, ClientConfig.BACKENDS_CAP), Settings.lightSteps(ClientConfig.BACKENDS_CAP, 32),
            "no step at a lower cap, which the last one is");
    }

    @Test
    void aNumberFromTheFileHasItsOwnStep() {
        List<Integer> steps = Settings.lightSteps(100, CAP);
        assertEquals(7, steps.indexOf(100));
        assertEquals(steps.stream().sorted().distinct().toList(), steps);
        assertEquals(Settings.lightSteps(64, CAP), Settings.lightSteps(ClientConfig.BACKENDS_CAP, CAP));
    }

    @Test
    void aLoneRendererIsLeftToAuto() {
        assertEquals(List.of("auto", "none"), Settings.renderers(List.of("depth", "none")));
        assertEquals(List.of("auto", "depth", "veil", "none"), Settings.renderers(List.of("depth", "veil", "none")));
    }

    @Test
    void theResetPutsEveryDefaultIntoTheFileAndKeepsTheRest() throws IOException {
        Files.writeString(folder.resolve("luminel.json"), """
            {"backend": "none", "drawUnderShaderPacks": true, "shadows": false, "translucents": false, "beams": false,
            "maxLights": 8, "fullBright": false, "debugLine": false, "surfaceColor": true}
            """);
        ClientConfig.save(folder, Settings.defaults());
        assertEquals(ClientConfig.DEFAULTS, ClientConfig.load(folder));
        assertTrue(Files.readString(folder.resolve("luminel.json")).contains("\"surfaceColor\": true"));
    }

    @Test
    void noSettingIsListedTwice() {
        Stream<String> names = Settings.all().stream().map(Setting::name);
        assertEquals(Settings.all().size(), names.distinct().count());
    }

    private static <T> Component defaultLabel(Setting<T> setting) {
        return setting.label().apply(setting.byDefault());
    }

    /** Holds a label of ours to the language file; the game's own are its to name. */
    private static void assertLabeled(Component label) {
        assertTrue(label.getContents() instanceof TranslatableContents, () -> label + " is no text to translate");
        String key = ((TranslatableContents) label.getContents()).getKey();
        if (!key.startsWith("options.")) {
            assertTold(key);
        }
    }

    private static void assertTold(String key) {
        assertTrue(texts.has(key), () -> key + " is missing from en_us.json");
        assertFalse(texts.get(key).getAsString().isBlank(), key);
    }
}

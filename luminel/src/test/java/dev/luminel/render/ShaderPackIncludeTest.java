package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The shader-pack include, luminel.glsl (docs/shader-packs.md), against what it must agree with: its parts marked as
 * shared are Luminel's own lighting maths exactly as the renderer's include (lighting.glsl) has them, so that a light
 * a pack draws keeps the falloff, nearest point and facing it has in Luminel's renderer; its copies beside the jar's
 * are the same file; and the places it reads the texture's words from are those the packing writes them to
 * ({@link ShaderPackLights}). tools/include.mjs writes the shared parts and the copies.
 */
class ShaderPackIncludeTest {
    /** The renderer's lighting maths and the include, as the jar holds them. */
    private static final String LIGHTING = "/assets/luminel/shaders/include/lighting.glsl";
    private static final String INCLUDE = "/assets/luminel/shaderpack/luminel.glsl";
    /** The include's copies, from the repository's root, as tools/include.mjs makes them. */
    private static final List<String> COPIES = List.of("docs/luminel.glsl",
        "testpacks/luminel-test/shaders/lib/luminel.glsl");
    /** The lines a shared part lies between. */
    private static final String BEGIN = "// <shared with luminel.glsl>";
    private static final String END = "// </shared with luminel.glsl>";
    /** A constant the include declares: its name and its value. */
    private static final Pattern CONSTANT = Pattern.compile("^const u?int (\\w+) = (0x[0-9A-Fa-f]+|\\d+)u?;$",
        Pattern.MULTILINE);

    @Test
    void theSharedPartsAreTheRenderersLightingMaths() throws IOException {
        List<String> lighting = sharedParts(resource(LIGHTING));
        List<String> include = sharedParts(resource(INCLUDE));
        assertFalse(lighting.isEmpty(), "lighting.glsl marks the parts packs share");
        assertEquals(lighting.size(), include.size(), "luminel.glsl has a place for each shared part");
        for (int part = 0; part < lighting.size(); part++) {
            assertEquals(lighting.get(part), include.get(part), "shared part " + (part + 1) + " differs from"
                + " lighting.glsl's: run node tools/include.mjs");
        }
    }

    @Test
    void theCopiesAreTheJarsInclude() throws IOException {
        String include = resource(INCLUDE);
        Path root = repositoryRoot();
        for (String copy : COPIES) {
            assertEquals(include, Files.readString(root.resolve(copy)), copy + " is not the jar's luminel.glsl: run"
                + " node tools/include.mjs");
        }
    }

    @Test
    void theIncludeReadsTheWordsWhereThePackingWritesThem() throws IOException {
        Map<String, Long> declared = constants(resource(INCLUDE));
        Map<String, Integer> written = Map.ofEntries(
            Map.entry("LUMINEL_MAGIC", ShaderPackLights.MAGIC),
            Map.entry("LUMINEL_CONTRACT", ShaderPackLights.CONTRACT),
            Map.entry("LUMINEL_WIDTH", ShaderPackLights.WIDTH),
            Map.entry("LUMINEL_AT_CONTRACT", ShaderPackLights.AT_CONTRACT),
            Map.entry("LUMINEL_AT_COUNT", ShaderPackLights.AT_COUNT),
            Map.entry("LUMINEL_AT_LIGHTS", ShaderPackLights.AT_LIGHTS),
            Map.entry("LUMINEL_AT_LIGHT_WORDS", ShaderPackLights.AT_LIGHT_WORDS),
            Map.entry("LUMINEL_AT_TILES", ShaderPackLights.AT_TILES),
            Map.entry("LUMINEL_AT_TILE_WORDS", ShaderPackLights.AT_TILE_WORDS),
            Map.entry("LUMINEL_AT_TILE_LIGHTS", ShaderPackLights.AT_TILE_LIGHTS),
            Map.entry("LUMINEL_AT_COLUMNS", ShaderPackLights.AT_COLUMNS),
            Map.entry("LUMINEL_AT_ROWS", ShaderPackLights.AT_ROWS),
            Map.entry("LUMINEL_AT_GRID", ShaderPackLights.AT_GRID),
            Map.entry("LUMINEL_AT_VIEW", ShaderPackLights.AT_VIEW),
            Map.entry("LUMINEL_LIGHT_FIRST", ShaderPackLights.LIGHT_FIRST),
            Map.entry("LUMINEL_LIGHT_REACH", ShaderPackLights.LIGHT_REACH),
            Map.entry("LUMINEL_LIGHT_SECOND", ShaderPackLights.LIGHT_SECOND),
            Map.entry("LUMINEL_LIGHT_INTENSITY", ShaderPackLights.LIGHT_INTENSITY),
            Map.entry("LUMINEL_LIGHT_COLOUR", ShaderPackLights.LIGHT_COLOUR),
            Map.entry("LUMINEL_LIGHT_FADE", ShaderPackLights.LIGHT_FADE),
            Map.entry("LUMINEL_LIGHT_FACING", ShaderPackLights.LIGHT_FACING),
            Map.entry("LUMINEL_NUMBERS_A_WORD", ShaderPackLights.TILE_LIGHTS / (ShaderPackLights.TILE_WORDS - 1)));
        assertEquals(written.keySet(), declared.keySet(), "the include declares each place the packing writes");
        written.forEach((name, value) -> assertEquals(Integer.toUnsignedLong(value), declared.get(name), name));
    }

    @Test
    void theIncludeDeclaresTheSamplerPacksNameInTheirProperties() throws IOException {
        assertTrue(resource(INCLUDE).contains("uniform sampler2D luminelLights;\n"));
    }

    /** A resource of the jar's, as text. */
    private static String resource(String path) throws IOException {
        try (InputStream in = ShaderPackIncludeTest.class.getResourceAsStream(path)) {
            assertNotNull(in, path + " is in the jar");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** The parts of a text between each pair of markers, without the markers, in order. */
    private static List<String> sharedParts(String text) {
        List<String> parts = new ArrayList<>();
        int from = text.indexOf(BEGIN + "\n");
        while (from >= 0) {
            int start = from + BEGIN.length() + 1;
            int end = text.indexOf(END + "\n", start);
            assertTrue(end >= 0, BEGIN + " is closed");
            parts.add(text.substring(start, end));
            from = text.indexOf(BEGIN + "\n", end);
        }
        return parts;
    }

    /** The integer constants a GLSL text declares at the start of a line, by name. */
    private static Map<String, Long> constants(String text) {
        Map<String, Long> constants = new HashMap<>();
        Matcher matcher = CONSTANT.matcher(text);
        while (matcher.find()) {
            String value = matcher.group(2);
            constants.put(matcher.group(1), value.startsWith("0x") ? Long.parseLong(value.substring(2), 16)
                : Long.parseLong(value));
        }
        return constants;
    }

    /** The repository's root, which holds settings.gradle.kts, from where the tests run (a node's folder). */
    private static Path repositoryRoot() {
        Path at = Path.of("").toAbsolutePath();
        while (at != null && !Files.exists(at.resolve("settings.gradle.kts"))) {
            at = at.getParent();
        }
        assertNotNull(at, "the tests run inside the repository");
        return at;
    }
}

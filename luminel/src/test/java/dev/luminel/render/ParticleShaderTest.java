package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.render.ShaderContract.Block;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The particle vertex shader with what it imports, against what Luminel's particle pipelines give it: it declares no
 * sampler or uniform block beyond those, as 26.3 refuses a pipeline that leaves out any its shader declares.
 */
class ParticleShaderTest {
    private static final String SHADER = "/assets/luminel/shaders/core/particle.vsh";
    private static final String INCLUDES = "/assets/luminel/shaders/include/";
    /** An import of one of Luminel's includes, as 1.21.11's preprocessor or 26.3's names it. */
    private static final Pattern IMPORT = Pattern.compile("^#(?:moj_import|include) <luminel:([\\w.]+)>",
        Pattern.MULTILINE);
    static final Pattern SAMPLER = Pattern.compile("^uniform sampler2D (\\w+);", Pattern.MULTILINE);
    static final Pattern BLOCK = Pattern.compile("^layout\\(std140\\) uniform (\\w+)", Pattern.MULTILINE);
    /** The game's lightmap, which the game binds for its own particle shader. */
    private static final String LIGHTMAP = "Sampler2";

    @Test
    void itDeclaresOnlyTheSamplersThePipelineBinds() throws IOException {
        Set<String> expected = new HashSet<>(ShaderContract.particleSamplers());
        expected.add(LIGHTMAP);
        assertEquals(expected, declared(SHADER, SAMPLER));
    }

    @Test
    void itDeclaresOnlyTheBlocksThePipelineBinds() throws IOException {
        Set<String> bound = new HashSet<>();
        Block.LIT_POINTS.forEach(block -> bound.add(block.shaderName()));
        bound.add(Block.SHIP_SHADOWS.shaderName());
        bound.add(ShaderContract.PARTICLE_CAMERA_BLOCK);
        Set<String> declared = declared(SHADER, BLOCK);
        assertTrue(bound.containsAll(declared), "declared " + declared);
        Block.LIT_POINTS.forEach(block -> assertTrue(declared.contains(block.shaderName()), block.shaderName()));
    }

    /** What a shader and the includes it imports declare, by a pattern's first group. */
    static Set<String> declared(String shader, Pattern declaration) throws IOException {
        Set<String> names = new HashSet<>();
        for (String source : withImports(shader)) {
            Matcher found = declaration.matcher(source);
            while (found.find()) {
                names.add(found.group(1));
            }
        }
        return names;
    }

    private static List<String> withImports(String path) throws IOException {
        String shader = resource(path);
        List<String> sources = new ArrayList<>(List.of(shader));
        Matcher imported = IMPORT.matcher(shader);
        while (imported.find()) {
            sources.add(resource(INCLUDES + imported.group(1)));
        }
        return sources;
    }

    private static String resource(String path) throws IOException {
        try (InputStream in = ParticleShaderTest.class.getResourceAsStream(path)) {
            assertNotNull(in, path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}

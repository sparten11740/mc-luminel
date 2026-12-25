package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * 1.21.1's core shader programs against the shaders they name: each lists exactly the samplers those read, as the game
 * binds only the samplers a program lists and warns of one listed that the compiled program has dropped; and each first
 * pass defines what its shader asks.
 */
class CoreShaderProgramsTest {
    private static final List<String> PROGRAMS = programs();
    /** The samplers of the game's own shaders a program names: the particles' sprites. */
    private static final Map<String, Set<String>> GAME_SAMPLERS = Map.of("particle.fsh", Set.of("Sampler0"));
    private static final String LUMINEL = "luminel:";
    /** How a shader's own define begins. */
    private static final String DEFINE = "#define ";

    /**
     * The particles', the pieces', the hand's, mods' quads' and the light shader's programs: the two putting the first
     * pass's pixels kept at half the resolution together, lean and letting go a light's own block's, and the second
     * pass and the first by each shader, each reading the volumes plainly, partially and wrapping, drawn whole and at
     * half the resolution, the first filling in what its composite leaves and the second putting its own together.
     */
    static List<String> programs() {
        List<String> programs = new ArrayList<>(List.of("particle", "piece", "hand_light", "lit_quads",
            "depth_lights_composite", "depth_lights_own_skip_composite", "haze_depths", "haze", "haze_rich",
            "haze_composite"));
        for (String reads : List.of("", "_partial", "_wrapping")) {
            for (String form : List.of("", "_half", "_composite")) {
                programs.add("depth_lights_translucent" + reads + form);
            }
            for (DepthGpu.Shading shading : DepthGpu.Shading.values()) {
                addFirstPass(programs, "depth_lights" + shading.program + reads);
            }
        }
        return List.copyOf(programs);
    }

    /** A first pass's programs by a shader's name: drawn whole, at half the resolution, and filling in. */
    private static void addFirstPass(List<String> programs, String shader) {
        for (String form : List.of("", "_half", "_fill")) {
            programs.add(shader + form);
        }
    }

    @Test
    void eachProgramListsTheSamplersItsShadersRead() throws IOException {
        assumeTrue(ShaderDeclarations.programsInJson(), "core shader programs are 1.21.1's");
        for (String program : PROGRAMS) {
            JsonObject json = JsonParser.parseString(ShaderDeclarations.coreFile(program + ".json")).getAsJsonObject();
            Set<String> listed = new HashSet<>();
            for (JsonElement sampler : json.getAsJsonArray("samplers")) {
                listed.add(sampler.getAsJsonObject().get("name").getAsString());
            }
            Set<String> read = samplersOf(json.get("vertex").getAsString() + ".vsh");
            read.addAll(samplersOf(json.get("fragment").getAsString() + ".fsh"));
            assertEquals(read, listed, program);
        }
    }

    /**
     * Each first pass's fragment shader defines what its shader names ({@link DepthGpu.Shading#defines}) and what its
     * reading of the volumes and its form add, and nothing else, as the 1.21.11 tree's pipelines do.
     */
    /**
     * Each program blends as the game's 1.20.1 core shaders all do or not at all, as GameBlend can only put back a
     * cached mode that differs from the game's in whether it blends.
     */
    @Test
    void eachProgramBlendsAsTheGameDoesOrNot() throws IOException {
        assumeTrue(ShaderDeclarations.programsInJson(), "core shader programs are 1.21.1's");
        JsonElement game = JsonParser.parseString(
            "{\"func\": \"add\", \"srcrgb\": \"srcalpha\", \"dstrgb\": \"1-srcalpha\"}");
        for (String program : PROGRAMS) {
            JsonElement blend = JsonParser.parseString(ShaderDeclarations.coreFile(program + ".json")).getAsJsonObject()
                .get("blend");
            assertTrue(blend == null || blend.equals(game), program + " blends " + blend);
        }
    }

    @Test
    void eachFirstPassDefinesItsShadersDefines() throws IOException {
        assumeTrue(ShaderDeclarations.programsInJson(), "core shader programs are 1.21.1's");
        Map<String, List<String>> reads = Map.of("", List.of(), "_partial", List.of(ShaderContract.PARTIAL_DEFINE),
            "_wrapping", List.of(ShaderContract.PARTIAL_DEFINE, ShaderContract.WRAPPING_DEFINE));
        Map<String, List<String>> forms = Map.of("", List.of(), "_half", List.of(ShaderContract.HALF_LIGHT_DEFINE),
            "_fill", List.of(ShaderContract.HALF_FILL_DEFINE));
        for (DepthGpu.Shading shading : DepthGpu.Shading.values()) {
            for (Map.Entry<String, List<String>> read : reads.entrySet()) {
                assertDefines(shading, read, forms);
            }
        }
    }

    /** Holds a shader's first passes reading the volumes so, in every form, to the defines they ask. */
    private static void assertDefines(DepthGpu.Shading shading, Map.Entry<String, List<String>> read,
        Map<String, List<String>> forms) throws IOException {
        for (Map.Entry<String, List<String>> form : forms.entrySet()) {
            String shader = "depth_lights" + shading.program + read.getKey() + form.getKey() + ".fsh";
            Set<String> defines = new HashSet<>(shading.defines);
            defines.addAll(read.getValue());
            defines.addAll(form.getValue());
            Set<String> written = new HashSet<>();
            ShaderDeclarations.coreFile(shader).lines().filter(line -> line.startsWith(DEFINE))
                .forEach(line -> written.add(line.substring(DEFINE.length()).trim()));
            assertEquals(defines, written, shader);
        }
    }

    /** What one of the program's shaders reads, Luminel's worked out from the jar and the game's as known. */
    private static Set<String> samplersOf(String shader) throws IOException {
        if (!shader.startsWith(LUMINEL)) {
            assertNotNull(GAME_SAMPLERS.get(shader), "the game's " + shader);
            return new HashSet<>(GAME_SAMPLERS.get(shader));
        }
        return ShaderDeclarations.of(shader.substring(LUMINEL.length()), Set.of()).samplersRead();
    }
}

package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * 1.21.1's core shader programs against the shaders they name: each lists exactly the samplers those read, as the game
 * binds only the samplers a program lists and warns of one listed that the compiled program has dropped.
 */
class CoreShaderProgramsTest {
    private static final List<String> PROGRAMS = List.of("particle", "hand_light", "depth_lights",
        "depth_lights_stand_in", "depth_lights_translucent", "depth_lights_partial", "depth_lights_stand_in_partial",
        "depth_lights_translucent_partial", "depth_lights_wrapping", "depth_lights_stand_in_wrapping",
        "depth_lights_translucent_wrapping");
    /** The samplers of the game's own shaders a program names: the particles' sprites. */
    private static final Map<String, Set<String>> GAME_SAMPLERS = Map.of("particle.fsh", Set.of("Sampler0"));
    private static final String LUMINEL = "luminel:";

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

    /** What one of the program's shaders reads, Luminel's worked out from the jar and the game's as known. */
    private static Set<String> samplersOf(String shader) throws IOException {
        if (!shader.startsWith(LUMINEL)) {
            assertNotNull(GAME_SAMPLERS.get(shader), "the game's " + shader);
            return new HashSet<>(GAME_SAMPLERS.get(shader));
        }
        return ShaderDeclarations.of(shader.substring(LUMINEL.length()), Set.of()).samplersRead();
    }
}

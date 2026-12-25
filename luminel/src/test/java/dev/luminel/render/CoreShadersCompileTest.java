package dev.luminel.render;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 1.21.1's core shader programs compile, each stage as the game puts it together ({@link GlslCheck}). */
class CoreShadersCompileTest {
    @Test
    void everyProgramsStagesCompile() throws Exception {
        assumeTrue(ShaderDeclarations.programsInJson(), "core shader programs are 1.21.1's");
        List<GlslCheck.Stage> stages = new ArrayList<>();
        for (String program : CoreShaderProgramsTest.programs()) {
            JsonObject json = JsonParser.parseString(ShaderDeclarations.coreFile(program + ".json")).getAsJsonObject();
            stages.add(new GlslCheck.Stage(core(json.get("vertex").getAsString()), true, Map.of()));
            stages.add(new GlslCheck.Stage(core(json.get("fragment").getAsString()), false, Map.of()));
            if (program.startsWith("depth_lights")) {
                stages.add(new GlslCheck.Stage(core(json.get("fragment").getAsString()), false,
                    Map.of(ShaderContract.MASKS_DEFINE, "")));
            }
        }
        GlslCheck.assertCompile(stages, false);
    }

    /** A program's shader by the id its JSON names it by, the game's own without a namespace. */
    private static String core(String named) {
        int colon = named.indexOf(':');
        String namespace = colon < 0 ? "minecraft" : named.substring(0, colon);
        return namespace + ":core/" + named.substring(colon + 1);
    }
}

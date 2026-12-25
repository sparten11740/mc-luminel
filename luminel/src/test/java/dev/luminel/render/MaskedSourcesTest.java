package dev.luminel.render;
//? if <1.21.11 {

/*import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

/^* The twin of a light shader drawing lights through their masks is its own files, changed as they are read. ^/
class MaskedSourcesTest {
    @Test
    void theTwinHasTheDefineTheSamplerAndAFragmentShaderOfItsOwnName() throws Exception {
        String fragment = ShaderDeclarations.coreFile("depth_lights_sky.fsh");
        assertTrue(fragment.startsWith("#version 330\n"));
        assertEquals("#version 330\n#define MASKS\n" + fragment.substring("#version 330\n".length()),
            MaskedSources.fragment(fragment));
        JsonObject json = JsonParser.parseString(MaskedSources.json(ShaderDeclarations.coreFile(
            "depth_lights_sky.json"))).getAsJsonObject();
        assertEquals("luminel:depth_lights_sky_masked", json.get("fragment").getAsString(),
            "the game would give a twin of the same name the shader it compiled for the first");
        assertEquals("luminel:depth_lights", json.get("vertex").getAsString());
        assertTrue(json.getAsJsonArray("samplers").toString().contains("MaskSampler"));
    }
}
*///?}

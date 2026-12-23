package dev.luminel.render;
//? if <1.21.11 {
/*import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/^* The choice of programs across stock and overridden resource loads on 1.21.1. ^/
class StockShadersTest {
    private static InputStream bundled(ResourceLocation name) {
        return StockShadersTest.class.getResourceAsStream("/assets/" + name.getNamespace() + "/" + name.getPath());
    }

    @Test
    void aPackReplacingAnyPartOfTheShaderKeepsIndependentFillsUntilItIsRemoved() {
        assertTrue(StockShaders.match(StockShadersTest::bundled));
        for (String file : List.of("core/depth_lights_sky_fill.json", "core/depth_lights_stand_in.fsh",
            "core/depth_lights_sky_partial_fill.fsh", "include/depth_lights.glsl", "core/depth_lights.vsh")) {
            assertFalse(StockShaders.match(name -> name.getPath().equals("shaders/" + file)
                ? new ByteArrayInputStream(new byte[0]) : bundled(name)), file);
        }
        assertFalse(StockShaders.match(StockShadersTest::missingFill));
        assertTrue(StockShaders.match(StockShadersTest::bundled));
    }

    private static InputStream missingFill(ResourceLocation name) throws FileNotFoundException {
        if (name.getPath().equals("shaders/core/depth_lights_stand_in_fill.fsh")) {
            throw new FileNotFoundException(name.toString());
        }
        return bundled(name);
    }

    @Test
    void onlyUnblendedFillsShareTheirWholePrograms() {
        Set<String> all = names(false);
        Set<String> shared = names(true);
        assertEquals(69, all.size());
        assertEquals(54, shared.size());
        for (String name : all) {
            boolean fill = name.endsWith("_fill");
            boolean unblended = name.startsWith("depth_lights_sky") || name.startsWith("depth_lights_stand_in");
            assertEquals(!fill || !unblended, shared.contains(name), name);
        }
        assertEquals(all, names(false));
    }

    private static Set<String> names(boolean shared) {
        List<LightShaders.Program> programs = LightShaders.programs(shared);
        Set<String> names = programs.stream().map(program -> program.name().getPath()).collect(Collectors.toSet());
        assertEquals(programs.size(), names.size());
        return names;
    }
}
*///?}

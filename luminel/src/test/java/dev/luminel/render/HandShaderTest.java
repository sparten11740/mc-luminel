package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.util.HashSet;
import org.junit.jupiter.api.Test;

/**
 * The shader drawing the hand's lightmap as its pipeline compiles it, against what that pipeline binds: 26.3 refuses a
 * pipeline that leaves out a sampler or block its shader declares, read or not.
 */
class HandShaderTest {
    private static final String SHADER = "hand_light.fsh";

    @Test
    void itDeclaresWhatItsPipelineBinds() throws IOException {
        ShaderDeclarations declared = ShaderDeclarations.of(SHADER, ShaderDeclarations.litPointDefines());
        assertEquals(new HashSet<>(ShaderContract.handSamplers()), declared.samplers());
        assertEquals(ShaderDeclarations.litPointBlocks(), declared.blocks());
    }
}

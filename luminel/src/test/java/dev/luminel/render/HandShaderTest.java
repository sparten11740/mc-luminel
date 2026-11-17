package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.util.HashSet;
import org.junit.jupiter.api.Test;

/**
 * The shader drawing the hand's lightmap as its pipeline compiles it, against the blocks that pipeline binds and the
 * samplers {@link ShaderContract#handSamplers} says it reads.
 */
class HandShaderTest {
    private static final String SHADER = "hand_light.fsh";

    @Test
    void itReadsItsSamplersAndDeclaresItsBlocks() throws IOException {
        ShaderDeclarations declared = ShaderDeclarations.of(SHADER, ShaderDeclarations.litPointDefines());
        assertEquals(new HashSet<>(ShaderContract.handSamplers()), declared.samplersRead());
        assertEquals(ShaderDeclarations.litPointBlocks(), declared.blocks());
    }
}

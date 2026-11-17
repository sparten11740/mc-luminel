package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.luminel.render.ShaderContract.Block;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The shader drawing the hand's lightmap with what it imports, against what its pipeline gives it: it declares no
 * sampler or uniform block beyond those, as 26.3 refuses a pipeline that leaves out any its shader declares.
 */
class HandShaderTest {
    private static final String SHADER = "/assets/luminel/shaders/core/hand_light.fsh";

    @Test
    void itDeclaresOnlyTheSamplersThePipelineBinds() throws IOException {
        assertEquals(new HashSet<>(ShaderContract.handSamplers()),
            ParticleShaderTest.declared(SHADER, ParticleShaderTest.SAMPLER));
    }

    /** But for the ships' shadows, which only 1.21.1's shader defines in, and binds. */
    @Test
    void itDeclaresOnlyTheBlocksThePipelineBinds() throws IOException {
        Set<String> bound = new HashSet<>();
        Block.LIT_POINTS.forEach(block -> bound.add(block.shaderName()));
        Set<String> declared = ParticleShaderTest.declared(SHADER, ParticleShaderTest.BLOCK);
        declared.remove(Block.SHIP_SHADOWS.shaderName());
        assertEquals(bound, declared);
    }
}

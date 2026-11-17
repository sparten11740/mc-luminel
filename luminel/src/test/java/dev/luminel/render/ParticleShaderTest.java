package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The particle vertex shader as each of Luminel's particle pipelines compiles it, against what that pipeline binds:
 * 26.3 refuses a pipeline that leaves out a sampler or block its shader declares, read or not.
 */
class ParticleShaderTest {
    private static final String SHADER = "particle.vsh";
    /** The game's lightmap, which the game binds for its own particle shader. */
    private static final String LIGHTMAP = "Sampler2";

    /** The opaque and translucent pipelines from 1.21.11, and 1.21.1's core shader. */
    @Test
    void itDeclaresWhatThePipelinesDrawnAfterTheLightsBind() throws IOException {
        ShaderDeclarations declared = ShaderDeclarations.of(SHADER, ShaderDeclarations.litPointDefines());
        assertEquals(samplers(), declared.samplers());
        assertEquals(ShaderDeclarations.litPointBlocks(), declared.blocks());
    }

    @Test
    void itDeclaresTheCameraForThePipelineDrawnBeforeTheLights() throws IOException {
        assumeFalse(ShaderDeclarations.programsInJson(), "1.21.1 draws every particle once the lights are");
        Set<String> defines = new HashSet<>(ShaderDeclarations.litPointDefines());
        defines.add(ShaderContract.BEFORE_LIGHTS_DEFINE);
        ShaderDeclarations declared = ShaderDeclarations.of(SHADER, defines);
        Set<String> blocks = ShaderDeclarations.litPointBlocks();
        blocks.add(ShaderContract.PARTICLE_CAMERA_BLOCK);
        assertEquals(samplers(), declared.samplers());
        assertEquals(blocks, declared.blocks());
    }

    /** What Luminel binds a particle pipeline and the game's lightmap. */
    private static Set<String> samplers() {
        Set<String> samplers = new HashSet<>(ShaderContract.particleSamplers());
        samplers.add(LIGHTMAP);
        return samplers;
    }
}

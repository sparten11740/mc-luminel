package dev.luminel.render;
//? if >=1.21.11 {

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.UniformType;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
//? if >=26.2
/*import com.mojang.blaze3d.pipeline.BindGroupLayout;*/

/**
 * The pipelines of the light shader, the first pass, the second and each variant, and of the hand's lightmap, against
 * what their shaders' stages declare under each pipeline's defines: the uniform blocks, and the samplers this version
 * asks a pipeline to name ({@link ShaderDeclarations#samplersNamed}); and each of Luminel's passes binding just the
 * samplers its pipeline names.
 */
class LightPipelinesTest {
    /** The light shader's pipelines, each a variant of it, as {@link LightPipelines} names them. */
    private static final String VARIANTS = "pipeline/depth_lights";
    private static final String SHADER = "depth_lights";
    /** The hand's lightmap's fragment shader; its vertex shader, the game's screen quad, declares nothing. */
    private static final String HAND_SHADER = "hand_light.fsh";
    /** The uniform blocks the game's includes the light shader imports declare. */
    private static final Map<String, Set<String>> GAME_BLOCKS = Map.of("fog.glsl", Set.of(LightPipelines.FOG_UNIFORM));

    @Test
    void eachVariantNamesWhatItsShaderDeclares() throws IOException {
        List<RenderPipeline> variants = LightPipelines.all().stream()
            .filter(pipeline -> pipeline.getLocation().getPath().startsWith(VARIANTS)).toList();
        for (boolean partial : new boolean[] {false, true}) {
            assertTrue(variants.containsAll(List.of(LightPipelines.lights(partial), LightPipelines.standIn(partial),
                LightPipelines.translucents(partial))), "the first pass, its stand-in variant and the second pass are"
                + " found, " + (partial ? "reading partial volumes" : "plain"));
        }
        for (RenderPipeline variant : variants) {
            assertNamesWhatItsStagesAsk(variant, ShaderDeclarations.of(SHADER + ".vsh", defines(variant)),
                ShaderDeclarations.of(SHADER + ".fsh", defines(variant)));
        }
    }

    @Test
    void theHandsPipelineNamesWhatItsShaderDeclares() throws IOException {
        RenderPipeline hand = LightPipelines.handLight();
        assertNamesWhatItsStagesAsk(hand, ShaderDeclarations.of(HAND_SHADER, defines(hand)));
    }

    /** The light shader's, the hand's and the particles' pipelines; mods' quads bind none of Luminel's samplers. */
    @Test
    void eachPassBindsTheSamplersItsPipelineNames() {
        Set<String> luminels = new HashSet<>(ShaderContract.samplers(true));
        luminels.add(ShaderContract.DEPTH_BEFORE_SAMPLER);
        List<RenderPipeline> quads = List.of(LightPipelines.quads(true), LightPipelines.quads(false));
        for (RenderPipeline pipeline : LightPipelines.all()) {
            Set<String> named = namedSamplers(pipeline);
            named.retainAll(luminels);
            assertEquals(quads.contains(pipeline) ? null : named, LightPipelines.samplers(pipeline),
                pipeline.getLocation().toString());
        }
    }

    /** Holds the blocks and samplers a pipeline names to those its stages declare and ask for. */
    private static void assertNamesWhatItsStagesAsk(RenderPipeline pipeline, ShaderDeclarations... stages) {
        String name = pipeline.getLocation().toString();
        assertEquals(blocks(stages), namedBlocks(pipeline), name);
        assertEquals(samplers(stages), namedSamplers(pipeline), name);
    }

    /** The defines a pipeline gives its shaders, flags and values alike. */
    private static Set<String> defines(RenderPipeline pipeline) {
        Set<String> defines = new HashSet<>(pipeline.getShaderDefines().flags());
        defines.addAll(pipeline.getShaderDefines().values().keySet());
        return defines;
    }

    /** The blocks the stages declare, those of the game's includes among them. */
    private static Set<String> blocks(ShaderDeclarations... stages) {
        Set<String> blocks = new HashSet<>();
        for (ShaderDeclarations stage : stages) {
            blocks.addAll(stage.blocks());
            stage.gameImports().forEach(file -> blocks.addAll(gameBlocks(file)));
        }
        return blocks;
    }

    private static Set<String> gameBlocks(String file) {
        assertNotNull(GAME_BLOCKS.get(file), "the game's " + file);
        return GAME_BLOCKS.get(file);
    }

    /** The samplers the stages ask the pipeline to name. */
    private static Set<String> samplers(ShaderDeclarations... stages) {
        Set<String> samplers = new HashSet<>();
        for (ShaderDeclarations stage : stages) {
            samplers.addAll(stage.samplersNamed());
        }
        return samplers;
    }

    /** The uniform blocks a pipeline names, as its version keeps them. */
    private static Set<String> namedBlocks(RenderPipeline pipeline) {
        //? if <26.2 {
        return pipeline.getUniforms().stream().filter(uniform -> uniform.type() == UniformType.UNIFORM_BUFFER)
            .map(RenderPipeline.UniformDescription::name).collect(Collectors.toSet());
        //?} else
        /*return named(pipeline, UniformType.UNIFORM_BUFFER);*/
    }

    /** The samplers a pipeline names, as its version keeps them. */
    private static Set<String> namedSamplers(RenderPipeline pipeline) {
        //? if <26.2 {
        return new HashSet<>(pipeline.getSamplers());
        //?}
        //? if >=26.2 && <26.3
        /*return new HashSet<>(BindGroupLayout.flattenSamplers(pipeline.getBindGroupLayouts()));*/
        //? if >=26.3
        /*return named(pipeline, UniformType.COMBINED_IMAGE_SAMPLER);*/
    }
    //? if >=26.2 {

    /*private static Set<String> named(RenderPipeline pipeline, UniformType type) {
        return BindGroupLayout.flattenUniforms(pipeline.getBindGroupLayouts()).stream()
            .filter(uniform -> uniform.type() == type).map(BindGroupLayout.UniformDescription::name)
            .collect(Collectors.toSet());
    }
    *///?}
}
//?}

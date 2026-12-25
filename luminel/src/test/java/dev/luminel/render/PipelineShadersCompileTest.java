package dev.luminel.render;
//? if >=1.21.11 {

import com.mojang.blaze3d.pipeline.RenderPipeline;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
//? if >=26.3 {
/*import com.mojang.renderpearl.api.pipeline.ShaderType;
*///?}

/** Every pipeline's stages compile under its defines, as the game puts them together ({@link GlslCheck}). */
class PipelineShadersCompileTest {
    /** Whether this version writes its shaders for Vulkan's semantics ({@code gl_VertexIndex}), as 26.3 does. */
    //? if >=26.3 {
    /*private static final boolean VULKAN_GLSL = true;
    *///?} else
    private static final boolean VULKAN_GLSL = false;

    @Test
    void everyPipelinesStagesCompile() throws Exception {
        List<GlslCheck.Stage> stages = new ArrayList<>();
        List<RenderPipeline> pipelines = new ArrayList<>(LightPipelinesTest.plain());
        pipelines.addAll(LightPipelinesTest.masked());
        pipelines.addAll(LightPipelinesTest.HAZES);
        //? if >=26.3
        /*pipelines.add(LightPipelines.ALPHA_FILLED);*/
        for (RenderPipeline pipeline : pipelines) {
            Map<String, String> defines = new TreeMap<>(pipeline.getShaderDefines().values());
            pipeline.getShaderDefines().flags().forEach(flag -> defines.put(flag, ""));
            //? if >=26.3 {
            /*stages.add(new GlslCheck.Stage(pipeline.getShaders().get(ShaderType.VERTEX).toString(), true, defines));
            stages.add(new GlslCheck.Stage(pipeline.getShaders().get(ShaderType.FRAGMENT).toString(), false, defines));
            *///?} else {
            stages.add(new GlslCheck.Stage(pipeline.getVertexShader().toString(), true, defines));
            stages.add(new GlslCheck.Stage(pipeline.getFragmentShader().toString(), false, defines));
            //?}
        }
        GlslCheck.assertCompile(stages, VULKAN_GLSL);
    }
}
//?}

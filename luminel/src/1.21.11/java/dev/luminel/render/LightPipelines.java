package dev.luminel.render;

//? if <26.3 {
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.UniformType;
import dev.luminel.Luminel;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.Identifier;
//? if <26.1 {
import com.mojang.blaze3d.platform.DepthTestFunction;
//?}
//? if <26.2 {
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
//?} else {
/*import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.platform.BlendFactor;
*///?}
//? if >=26.1 {
/*import com.mojang.blaze3d.pipeline.ColorTargetState;
import java.util.Optional;
*///?}

/**
 * The render pipelines of the depth renderer, one for each shaping mode: the same full-screen fragment shader
 * ({@code assets/luminel/shaders/core/depth_lights.fsh}) compiled with that mode's define, over the game's own
 * screen-triangle vertex shader, blended into the main colour target without touching depth. On NeoForge the game
 * compiles them as it loads its shaders, so a broken shader fails loudly at start-up rather than on the first light;
 * Fabric has no such registration, so there they compile as the first light is drawn. 26.1 states a pipeline's colour
 * target and depth as states of their own, and 26.2 gathers its uniforms and samplers in a bind group layout and names
 * the colour target's format.
 */
public final class LightPipelines {
    /** The uniform blocks the renderer fills each frame, as the shader names them: the frame's, and the lights'. */
    public static final String FRAME_UNIFORM = "LuminelFrame";
    public static final String LIGHTS_UNIFORM = "LuminelLights";
    /** The game's own projection of the level, as its shaders name it, which the shader inverts. */
    public static final String PROJECTION_UNIFORM = "Projection";
    /** The main target's depth, read as a texture. */
    public static final String DEPTH_SAMPLER = "DepthSampler";
    /** A copy of the main target's colour, read by the modes that shape light by what is on screen. */
    public static final String SCENE_SAMPLER = "SceneSampler";
    /** The define the shader picks its mode by. */
    private static final String SHAPING_DEFINE = "SHAPING";
    /** The define giving the shader the room in the uniform block, as {@link DepthLightRenderer#MAX_LIGHTS}. */
    private static final String MAX_LIGHTS_DEFINE = "MAX_LIGHTS";
    /** Light multiplied by what is on screen and added to it: out = scene * light + scene. */
    //? if <26.2 {
    private static final BlendFunction SCENE_MODULATED = new BlendFunction(SourceFactor.DST_COLOR, DestFactor.ONE);
    //?} else
    /*private static final BlendFunction SCENE_MODULATED = new BlendFunction(BlendFactor.DST_COLOR, BlendFactor.ONE);*/

    private static final Map<Shaping, RenderPipeline> PIPELINES = build();

    private LightPipelines() {
    }

    /** The pipeline drawing lights in that mode. */
    public static RenderPipeline of(Shaping shaping) {
        return PIPELINES.get(shaping);
    }

    /** Every pipeline, for NeoForge to register with the game. */
    public static List<RenderPipeline> all() {
        return List.copyOf(PIPELINES.values());
    }

    private static Map<Shaping, RenderPipeline> build() {
        Map<Shaping, RenderPipeline> pipelines = new EnumMap<>(Shaping.class);
        for (Shaping shaping : Shaping.values()) {
            pipelines.put(shaping, pipeline(shaping));
        }
        return pipelines;
    }

    private static RenderPipeline pipeline(Shaping shaping) {
        String name = shaping.name().toLowerCase();
        BlendFunction blend = shaping == Shaping.SCENE ? SCENE_MODULATED : BlendFunction.ADDITIVE;
        RenderPipeline.Builder builder = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "pipeline/depth_lights_" + name))
            .withVertexShader("core/screenquad")
            .withFragmentShader(Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "core/depth_lights"))
            .withShaderDefine(SHAPING_DEFINE, shaping.define())
            .withShaderDefine(MAX_LIGHTS_DEFINE, DepthLightRenderer.MAX_LIGHTS);
        //? if <26.2 {
        builder.withUniform(PROJECTION_UNIFORM, UniformType.UNIFORM_BUFFER)
            .withUniform(FRAME_UNIFORM, UniformType.UNIFORM_BUFFER)
            .withUniform(LIGHTS_UNIFORM, UniformType.UNIFORM_BUFFER)
            .withSampler(DEPTH_SAMPLER)
            .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES);
        if (shaping.readsScene()) {
            builder.withSampler(SCENE_SAMPLER);
        }
        //?} else {
        /*BindGroupLayout.Builder bindings = BindGroupLayout.builder()
            .withUniform(PROJECTION_UNIFORM, UniformType.UNIFORM_BUFFER)
            .withUniform(FRAME_UNIFORM, UniformType.UNIFORM_BUFFER)
            .withUniform(LIGHTS_UNIFORM, UniformType.UNIFORM_BUFFER)
            .withSampler(DEPTH_SAMPLER);
        if (shaping.readsScene()) {
            bindings.withSampler(SCENE_SAMPLER);
        }
        builder.withBindGroupLayout(bindings.build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES);
        *///?}
        //? if <26.1 {
        builder.withBlend(blend)
            .withDepthWrite(false)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withColorWrite(true, false);
        //?}
        //? if >=26.1 && <26.2 {
        /*builder.withColorTargetState(new ColorTargetState(Optional.of(blend), ColorTargetState.WRITE_COLOR));
        *///?}
        //? if >=26.2 {
        /*builder.withColorTargetState(
            new ColorTargetState(Optional.of(blend), GpuFormat.RGBA8_UNORM, ColorTargetState.WRITE_COLOR));
        *///?}
        return builder.build();
    }
}
//?}

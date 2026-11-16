package dev.luminel.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.UniformType;
import dev.luminel.Luminel;
import dev.luminel.render.ShaderContract.Block;
import java.util.List;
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
//? if >=26.3 {
/*import net.minecraft.client.renderer.BindGroupLayouts;
*///?}

/**
 * The render pipelines of the depth renderer: the same shaders ({@code assets/luminel/shaders/core/depth_lights.vsh}
 * and {@code .fsh}), drawing one quad over the part of the screen the lights reach, screened into the main colour
 * target without touching depth or alpha, or written unblended by the stand-in pipeline. On NeoForge the game compiles
 * them as it loads its shaders, so a broken shader fails loudly at start-up rather than on the first light; Fabric has
 * no such registration, so there they compile as the first light is drawn. 26.1 states a pipeline's colour target and
 * depth as states of their own, 26.2 gathers its uniforms and samplers in a bind group layout and names the colour
 * target's format, and 26.3 takes the game's projection as a layout of the game's own and its samplers as uniforms.
 */
public final class LightPipelines {
    /** The game's own projection of the level, as its shaders name it, which the quad is drawn through. */
    public static final String PROJECTION_UNIFORM = "Projection";
    //? if >=26.2 {
    /*/^* The colour format of the main target, which the pipelines draw into and the renderer checks before drawing. ^/
    public static final GpuFormat TARGET_FORMAT = GpuFormat.RGBA8_UNORM;
    *///?}
    /**
     * Light screened into the headroom the surface has left: out = 1 - (1 - scene) * (1 - light), so overlapping
     * lights brighten towards white, in any order, and never past it, where adding them blew the picture out.
     */
    //? if <26.2 {
    private static final BlendFunction SCREENED = new BlendFunction(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_COLOR);
    //?} else {
    /*private static final BlendFunction SCREENED =
        new BlendFunction(BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_COLOR);
    *///?}
    /** The shaders, the vertex and the fragment shader under the same name. */
    private static final Identifier SHADER = Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "core/depth_lights");

    /** The pipeline drawing the lights, screened into the main colour. */
    private static final RenderPipeline LIGHTS = pipeline(false);
    /**
     * The pipeline for a frame with a light standing in for its block's game light. It writes the finished colour
     * unblended, the lights screened in the shader into the scene with that game light taken out, as no blend can
     * darken what it is screened into.
     */
    private static final RenderPipeline STAND_IN = pipeline(true);

    private LightPipelines() {
    }

    /** The pipeline drawing the lights of a frame without stand-ins. */
    public static RenderPipeline lights() {
        return LIGHTS;
    }

    /** Every pipeline, for NeoForge to register with the game. */
    public static List<RenderPipeline> all() {
        return List.of(LIGHTS, STAND_IN);
    }

    /** The pipeline for a frame with a light standing in for its block's game light. */
    public static RenderPipeline standIn() {
        return STAND_IN;
    }

    private static RenderPipeline pipeline(boolean standIn) {
        RenderPipeline.Builder builder = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath(Luminel.MOD_ID,
                "pipeline/depth_lights" + (standIn ? "_stand_in" : "")))
            .withVertexShader(SHADER)
            .withFragmentShader(SHADER)
            .withShaderDefine(ShaderContract.MAX_LIGHTS_DEFINE, LightBlocks.MAX_LIGHTS);
        if (standIn) {
            builder.withShaderDefine(ShaderContract.STAND_IN_DEFINE);
        }
        bind(builder, standIn);
        //? if <26.1 {
        if (standIn) {
            builder.withoutBlend();
        } else {
            builder.withBlend(SCREENED);
        }
        builder.withDepthWrite(false)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withColorWrite(true, false);
        //?}
        //? if >=26.1 && <26.2 {
        /*builder.withColorTargetState(new ColorTargetState(standIn ? Optional.empty() : Optional.of(SCREENED),
            ColorTargetState.WRITE_COLOR));
        *///?}
        //? if >=26.2 {
        /*builder.withColorTargetState(new ColorTargetState(standIn ? Optional.empty() : Optional.of(SCREENED),
            TARGET_FORMAT, ColorTargetState.WRITE_COLOR));
        *///?}
        return builder.build();
    }

    /** Names what a pipeline binds: the projection, the uniform blocks and its samplers, as its version takes them. */
    private static void bind(RenderPipeline.Builder builder, boolean standIn) {
        //? if <26.2 {
        builder.withUniform(PROJECTION_UNIFORM, UniformType.UNIFORM_BUFFER)
            .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES);
        for (Block block : Block.WITHOUT_SHIPS) {
            builder.withUniform(block.shaderName(), UniformType.UNIFORM_BUFFER);
        }
        for (String sampler : ShaderContract.samplers(standIn)) {
            builder.withSampler(sampler);
        }
        //?}
        //? if >=26.2 && <26.3 {
        /*BindGroupLayout.Builder bindings = BindGroupLayout.builder()
            .withUniform(PROJECTION_UNIFORM, UniformType.UNIFORM_BUFFER);
        for (Block block : Block.WITHOUT_SHIPS) {
            bindings.withUniform(block.shaderName(), UniformType.UNIFORM_BUFFER);
        }
        for (String sampler : ShaderContract.samplers(standIn)) {
            bindings.withSampler(sampler);
        }
        builder.withBindGroupLayout(bindings.build()).withPrimitiveTopology(PrimitiveTopology.TRIANGLES);
        *///?}
        //? if >=26.3 {
        /*BindGroupLayout.Builder bindings = BindGroupLayout.builder();
        for (Block block : Block.WITHOUT_SHIPS) {
            bindings.withUniform(block.shaderName(), UniformType.UNIFORM_BUFFER);
        }
        for (String sampler : ShaderContract.samplers(standIn)) {
            bindings.withUniform(sampler, UniformType.COMBINED_IMAGE_SAMPLER);
        }
        builder.withBindGroupLayout(BindGroupLayouts.PROJECTION).withBindGroupLayout(bindings.build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES);
        *///?}
    }
}

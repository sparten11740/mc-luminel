package dev.luminel.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.luminel.Luminel;
import dev.luminel.render.ShaderContract.Block;
import java.util.List;
//? if >=26.3
/*import java.util.ArrayList;*/
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
//? if <26.1 {
import com.mojang.blaze3d.platform.DepthTestFunction;
//?}
//? if <26.2 {
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.vertex.VertexFormat;
//?} else {
/*import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.platform.BlendFactor;
*///?}
//? if >=26.1 {
/*import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.platform.CompareOp;
import java.util.Optional;
*///?}
//? if >=26.3 {
/*import net.minecraft.client.renderer.BindGroupLayouts;
*///?}

/**
 * The depth renderer's render pipelines. Three draw the shaders {@code core/depth_lights}: one quad screened into the
 * main colour without touching depth or alpha, or written unblended by the stand-in pipeline, and screened again over
 * translucent geometry by the shader's variant for it. Two draw mods' quads
 * over the lit picture by the game's own shaders. NeoForge compiles them as the game loads its shaders, so a broken
 * shader fails at start-up; Fabric compiles them as each is first drawn with.
 */
public final class LightPipelines {
    /** The game's own projection of the level, as its shaders name it, which the quad is drawn through. */
    public static final String PROJECTION_UNIFORM = "Projection";
    /** The game's own fog over the level, as its shaders name it, which the lights are fogged by. */
    public static final String FOG_UNIFORM = "Fog";
    //? if >=26.2 {
    /*/^* The colour format of the main target, which the pipelines draw into and the renderer checks before drawing. ^/
    public static final GpuFormat TARGET_FORMAT = GpuFormat.RGBA8_UNORM;
    *///?}
    /**
     * Light screened into the headroom the surface has left, out = 1 - (1 - scene) * (1 - light), so overlapping lights
     * brighten towards white, in any order, and never past it.
     */
    //? if <26.2 {
    private static final BlendFunction SCREENED = new BlendFunction(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_COLOR);
    //?} else {
    /*private static final BlendFunction SCREENED =
        new BlendFunction(BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_COLOR);
    *///?}
    /** Colours times their alpha laid over the picture: alpha hides what lies behind, and none of it only adds. */
    //? if <26.2 {
    private static final BlendFunction PREMULTIPLIED =
        new BlendFunction(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
    //?} else {
    /*private static final BlendFunction PREMULTIPLIED =
        new BlendFunction(BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_ALPHA);
    *///?}
    /** The shaders, the vertex and the fragment shader under the same name. */
    private static final Identifier SHADER = Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "core/depth_lights");

    /** The pipeline drawing the lights, screened into the main colour. */
    private static final RenderPipeline LIGHTS = pipeline("", null, ShaderContract.samplers(false));
    /**
     * The pipeline for a frame with a light standing in for its block's game light: unblended, as its shader takes that
     * game light out of the scene, which no blend can darken.
     */
    private static final RenderPipeline STAND_IN = pipeline("_stand_in", ShaderContract.STAND_IN_DEFINE,
        ShaderContract.samplers(true));
    /** The pipeline of the second pass, screened into the translucent geometry drawn since the first. */
    private static final RenderPipeline TRANSLUCENTS = pipeline("_translucent", ShaderContract.TRANSLUCENT_DEFINE,
        translucentSamplers());
    /**
     * The pipelines drawing mods' quads, faded by the game's fog as its lightning is, by that shader, or unfogged by
     * its position-colour shader.
     */
    private static final RenderPipeline FOGGED_QUADS = makeQuads(true);
    private static final RenderPipeline PLAIN_QUADS = makeQuads(false);

    private LightPipelines() {
    }

    /** The pipeline drawing the lights of a frame without stand-ins. */
    public static RenderPipeline lights() {
        return LIGHTS;
    }

    /** Every pipeline, for NeoForge to register with the game. */
    public static List<RenderPipeline> all() {
        return List.of(LIGHTS, STAND_IN, TRANSLUCENTS, FOGGED_QUADS, PLAIN_QUADS);
    }

    /** The pipeline drawing mods' quads, faded by the game's fog or not. */
    public static RenderPipeline quads(boolean fogged) {
        return fogged ? FOGGED_QUADS : PLAIN_QUADS;
    }

    /** Depth tested as the level's is and never written, both sides drawn, alpha left as the picture has it. */
    private static RenderPipeline makeQuads(boolean fogged) {
        RenderPipeline.Builder builder = fogged ? foggedQuads()
            : RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET);
        builder.withLocation(Identifier.fromNamespaceAndPath(Luminel.MOD_ID,
            "pipeline/lit_quads" + (fogged ? "" : "_unfogged"))).withCull(false);
        //? if >=26.2 {
        /*builder.withColorTargetState(new ColorTargetState(Optional.of(PREMULTIPLIED), TARGET_FORMAT,
                ColorTargetState.WRITE_COLOR))
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false));
        *///?}
        //? if <26.1 {
        builder.withBlend(PREMULTIPLIED).withDepthWrite(false).withColorWrite(true, false);
        //?}
        //? if >=26.1 && <26.2 {
        /*builder.withColorTargetState(new ColorTargetState(Optional.of(PREMULTIPLIED), ColorTargetState.WRITE_COLOR))
            .withDepthStencilState(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, false));
        *///?}
        return builder.build();
    }

    /** The pipeline for a frame with a light standing in for its block's game light. */
    public static RenderPipeline standIn() {
        return STAND_IN;
    }

    /** The pipeline of the second pass, over translucent geometry. */
    public static RenderPipeline translucents() {
        return TRANSLUCENTS;
    }

    /** The second pass's samplers; 26.3 refuses a pipeline that leaves out one its shader declares, read or not. */
    private static List<String> translucentSamplers() {
        //? if <26.3 {
        return ShaderContract.translucentSamplers();
        //?} else {
        /*List<String> samplers = new ArrayList<>(ShaderContract.samplers(false));
        samplers.add(ShaderContract.DEPTH_BEFORE_SAMPLER);
        return samplers;
        *///?}
    }

    /** A pipeline of the light shader's variant a define names, or of its plain one; unblended for the stand-ins'. */
    private static RenderPipeline pipeline(String suffix, String define, List<String> samplers) {
        boolean standIn = ShaderContract.STAND_IN_DEFINE.equals(define);
        RenderPipeline.Builder builder = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "pipeline/depth_lights" + suffix))
            .withVertexShader(SHADER)
            .withFragmentShader(SHADER)
            .withShaderDefine(ShaderContract.MAX_LIGHTS_DEFINE, LightBlocks.MAX_LIGHTS);
        if (define != null) {
            builder.withShaderDefine(define);
        }
        bind(builder, samplers);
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

    /** Coloured quads through the game's lightning shader, which fades a colour by the fog. */
    private static RenderPipeline.Builder foggedQuads() {
        Identifier shader = Identifier.withDefaultNamespace("core/rendertype_lightning");
        RenderPipeline.Builder builder = RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
            .withVertexShader(shader)
            .withFragmentShader(shader);
        //? if <26.2 {
        return builder.withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS);
        //?} else {
        /*return builder.withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
            .withPrimitiveTopology(PrimitiveTopology.QUADS);
        *///?}
    }

    /** Names what a pipeline binds: the projection, the uniform blocks and its samplers, as its version takes them. */
    private static void bind(RenderPipeline.Builder builder, List<String> samplers) {
        //? if <26.2 {
        builder.withUniform(PROJECTION_UNIFORM, UniformType.UNIFORM_BUFFER)
            .withUniform(FOG_UNIFORM, UniformType.UNIFORM_BUFFER)
            .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES);
        for (Block block : Block.WITHOUT_SHIPS) {
            builder.withUniform(block.shaderName(), UniformType.UNIFORM_BUFFER);
        }
        for (String sampler : samplers) {
            builder.withSampler(sampler);
        }
        //?}
        //? if >=26.2 && <26.3 {
        /*BindGroupLayout.Builder bindings = BindGroupLayout.builder()
            .withUniform(PROJECTION_UNIFORM, UniformType.UNIFORM_BUFFER)
            .withUniform(FOG_UNIFORM, UniformType.UNIFORM_BUFFER);
        for (Block block : Block.WITHOUT_SHIPS) {
            bindings.withUniform(block.shaderName(), UniformType.UNIFORM_BUFFER);
        }
        for (String sampler : samplers) {
            bindings.withSampler(sampler);
        }
        builder.withBindGroupLayout(bindings.build()).withPrimitiveTopology(PrimitiveTopology.TRIANGLES);
        *///?}
        //? if >=26.3 {
        /*BindGroupLayout.Builder bindings = BindGroupLayout.builder();
        for (Block block : Block.WITHOUT_SHIPS) {
            bindings.withUniform(block.shaderName(), UniformType.UNIFORM_BUFFER);
        }
        for (String sampler : samplers) {
            bindings.withUniform(sampler, UniformType.COMBINED_IMAGE_SAMPLER);
        }
        builder.withBindGroupLayout(BindGroupLayouts.PROJECTION).withBindGroupLayout(BindGroupLayouts.FOG)
            .withBindGroupLayout(bindings.build()).withPrimitiveTopology(PrimitiveTopology.TRIANGLES);
        *///?}
    }
}

package dev.luminel.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.UniformType;
import dev.luminel.Luminel;
import java.util.ArrayList;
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
 * The render pipelines of the depth renderer, one for each shaping mode: the same shaders
 * ({@code assets/luminel/shaders/core/depth_lights.vsh} and {@code .fsh}) compiled with that mode's define, drawing
 * one quad over the part of the screen the lights reach, blended into the main colour target without touching
 * depth: the default shaping screened into it, the others added. Each reads a copy of the scene, which every mode
 * shapes its light by: the default grows each light by the share of the headroom the surface had filled and takes on
 * the surface's own colour, reading the game's lightmap and the grid of the game's light round the camera as well to
 * find it, the others multiply by the scene's colour or hue. Each reads the lights' visibility volumes too, a texture
 * with linear filtering and an entry for each light in a uniform block of its own, for the shadows of the lights that
 * ask for them. On NeoForge the game compiles them as it loads its shaders, so a broken shader fails loudly at start-up
 * rather than on the first light; Fabric has no such registration, so there they compile as the first light is drawn.
 * 26.1 states a pipeline's colour target and depth as states of their own, and 26.2 gathers its uniforms and samplers
 * in a bind group layout and names the colour target's format.
 */
public final class LightPipelines {
    /**
     * The uniform blocks the renderer fills each frame, as the shaders name them: the frame's, the lights' and the
     * quad's.
     */
    public static final String FRAME_UNIFORM = "LuminelFrame";
    public static final String LIGHTS_UNIFORM = "LuminelLights";
    public static final String QUAD_UNIFORM = "LuminelQuad";
    /** The game's own projection of the level, as its shaders name it, which the quad is drawn through. */
    public static final String PROJECTION_UNIFORM = "Projection";
    /** The main target's depth, read as a texture. */
    public static final String DEPTH_SAMPLER = "DepthSampler";
    /** A copy of the main target's colour as the level left it, before any light, read by every mode. */
    public static final String SCENE_SAMPLER = "SceneSampler";
    /**
     * The game's lightmap, the colour of its own light at each block and sky light level, read by the default shaping
     * to take the game's light out of what a surface shows ({@link GameLight}).
     */
    public static final String LIGHTMAP_SAMPLER = "LightmapSampler";
    /** The game's own light round the camera, a byte a block ({@link GameLightGrid}), read by the default shaping. */
    public static final String GAME_LIGHT_SAMPLER = "GameLightSampler";
    /**
     * The game's light round the camera without the blocks whose own light lights stand in for ({@link StandIns}), a
     * second texture laid out as the first, read by the stand-in pipeline.
     */
    public static final String GAME_LIGHT_WITHOUT_SAMPLER = "GameLightWithoutSampler";
    /** The define the stand-in pipeline's shader takes those blocks' light out of the picture by. */
    private static final String STAND_IN_DEFINE = "STAND_IN";
    /** Each light's entry for its visibility volume, a uniform block beside the lights'. */
    public static final String SHADOWS_UNIFORM = "LuminelShadows";
    /** The lights' visibility volumes, a texture read with linear filtering. */
    public static final String VOLUME_SAMPLER = "VolumeSampler";
    /** The texture the tiles list the lights in, a texel a tile and then a texel an entry, read as it is. */
    public static final String TILE_SAMPLER = "TileSampler";
    /** The define the shader picks its mode by. */
    private static final String SHAPING_DEFINE = "SHAPING";
    /** The define giving the shaders the room in the uniform blocks, as {@link LightBlocks#MAX_LIGHTS}. */
    private static final String MAX_LIGHTS_DEFINE = "MAX_LIGHTS";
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

    private static final Map<Shaping, RenderPipeline> PIPELINES = build();
    /**
     * The default shaping's pipeline for a frame with a light standing in for its block's game light. It writes the
     * finished colour unblended, the lights screened in the shader into the scene with that game light taken out, as
     * no blend can darken what it is screened into.
     */
    private static final RenderPipeline STAND_IN = pipeline(Shaping.ADDITIVE, true);

    private LightPipelines() {
    }

    /** The pipeline drawing lights in that mode. */
    public static RenderPipeline of(Shaping shaping) {
        return PIPELINES.get(shaping);
    }

    /** Every pipeline, for NeoForge to register with the game. */
    public static List<RenderPipeline> all() {
        List<RenderPipeline> all = new ArrayList<>(PIPELINES.values());
        all.add(STAND_IN);
        return List.copyOf(all);
    }

    /** The pipeline for a frame with a light standing in for its block's game light, in the default shaping. */
    public static RenderPipeline standIn() {
        return STAND_IN;
    }

    private static Map<Shaping, RenderPipeline> build() {
        Map<Shaping, RenderPipeline> pipelines = new EnumMap<>(Shaping.class);
        for (Shaping shaping : Shaping.values()) {
            pipelines.put(shaping, pipeline(shaping, false));
        }
        return pipelines;
    }

    private static RenderPipeline pipeline(Shaping shaping, boolean standIn) {
        String name = shaping.name().toLowerCase() + (standIn ? "_stand_in" : "");
        BlendFunction blend = shaping == Shaping.ADDITIVE ? SCREENED : BlendFunction.ADDITIVE;
        RenderPipeline.Builder builder = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "pipeline/depth_lights_" + name))
            .withVertexShader(SHADER)
            .withFragmentShader(SHADER)
            .withShaderDefine(SHAPING_DEFINE, shaping.define())
            .withShaderDefine(MAX_LIGHTS_DEFINE, LightBlocks.MAX_LIGHTS);
        if (standIn) {
            builder.withShaderDefine(STAND_IN_DEFINE);
        }
        //? if <26.2 {
        builder.withUniform(PROJECTION_UNIFORM, UniformType.UNIFORM_BUFFER)
            .withUniform(FRAME_UNIFORM, UniformType.UNIFORM_BUFFER)
            .withUniform(LIGHTS_UNIFORM, UniformType.UNIFORM_BUFFER)
            .withUniform(QUAD_UNIFORM, UniformType.UNIFORM_BUFFER)
            .withUniform(SHADOWS_UNIFORM, UniformType.UNIFORM_BUFFER)
            .withSampler(DEPTH_SAMPLER)
            .withSampler(SCENE_SAMPLER)
            .withSampler(VOLUME_SAMPLER)
            .withSampler(TILE_SAMPLER)
            .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES);
        if (shaping.readsGameLight()) {
            builder.withSampler(LIGHTMAP_SAMPLER).withSampler(GAME_LIGHT_SAMPLER);
        }
        if (standIn) {
            builder.withSampler(GAME_LIGHT_WITHOUT_SAMPLER);
        }
        //?} else {
        /*BindGroupLayout.Builder bindings = BindGroupLayout.builder()
            .withUniform(PROJECTION_UNIFORM, UniformType.UNIFORM_BUFFER)
            .withUniform(FRAME_UNIFORM, UniformType.UNIFORM_BUFFER)
            .withUniform(LIGHTS_UNIFORM, UniformType.UNIFORM_BUFFER)
            .withUniform(QUAD_UNIFORM, UniformType.UNIFORM_BUFFER)
            .withUniform(SHADOWS_UNIFORM, UniformType.UNIFORM_BUFFER)
            .withSampler(DEPTH_SAMPLER)
            .withSampler(SCENE_SAMPLER)
            .withSampler(VOLUME_SAMPLER)
            .withSampler(TILE_SAMPLER);
        if (shaping.readsGameLight()) {
            bindings.withSampler(LIGHTMAP_SAMPLER).withSampler(GAME_LIGHT_SAMPLER);
        }
        if (standIn) {
            bindings.withSampler(GAME_LIGHT_WITHOUT_SAMPLER);
        }
        builder.withBindGroupLayout(bindings.build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES);
        *///?}
        //? if <26.1 {
        if (standIn) {
            builder.withoutBlend();
        } else {
            builder.withBlend(blend);
        }
        builder.withDepthWrite(false)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withColorWrite(true, false);
        //?}
        //? if >=26.1 && <26.2 {
        /*builder.withColorTargetState(new ColorTargetState(standIn ? Optional.empty() : Optional.of(blend),
            ColorTargetState.WRITE_COLOR));
        *///?}
        //? if >=26.2 {
        /*builder.withColorTargetState(
            new ColorTargetState(standIn ? Optional.empty() : Optional.of(blend), GpuFormat.RGBA8_UNORM,
                ColorTargetState.WRITE_COLOR));
        *///?}
        return builder.build();
    }
}

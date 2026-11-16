package dev.luminel.render;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import dev.luminel.Luminel;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.resources.Identifier;

/**
 * The render pipelines of the depth renderer, one for each shaping mode: the same shaders
 * ({@code assets/luminel/shaders/core/depth_lights.vsh} and {@code .fsh}) compiled with that mode's define, drawing
 * one quad over the part of the screen the lights reach, blended into the main colour target's colour without
 * touching its alpha: the default shaping screened into it, the others added. Each takes the game's own projection
 * buffer beside the renderer's uniforms, since the quad is drawn through that projection and the shader inverts it,
 * and a copy of the scene, which every mode shapes its light by: the default grows each light by the share of the
 * headroom the surface had filled and takes on the surface's own colour, reading the game's lightmap and the grid of
 * the game's light round the camera as well to find it, the others multiply by the scene's colour or hue. Each reads
 * the lights' visibility volumes too, a texture with linear filtering and an entry for each light in a uniform block of
 * its own, for the shadows of the lights that ask for them. On NeoForge the game compiles them as it loads its shaders,
 * so a broken shader fails loudly at start-up rather than on the first light; Fabric has no such registration, so there
 * they compile as the first light is drawn.
 */
public final class LightPipelines {
    /**
     * The uniform blocks the renderer fills each frame, as the shaders name them: the frame's, the lights' and the
     * quad's.
     */
    public static final String FRAME_UNIFORM = "LuminelFrame";
    public static final String LIGHTS_UNIFORM = "LuminelLights";
    public static final String QUAD_UNIFORM = "LuminelQuad";
    /** The game's projection buffer, as its own include ({@code minecraft:projection.glsl}) names it. */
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
    /** Each light's entry for its visibility volume, a uniform block beside the lights'. */
    public static final String SHADOWS_UNIFORM = "LuminelShadows";
    /** The lights' visibility volumes, a texture read with linear filtering. */
    public static final String VOLUME_SAMPLER = "VolumeSampler";
    /** The texture the tiles list the lights in, a texel a tile and then a texel an entry, read as it is. */
    public static final String TILE_SAMPLER = "TileSampler";
    /** The colour format of the main target, which the pipelines draw into and the renderer checks before drawing. */
    /**
     * The game's light round the camera without the blocks whose own light lights stand in for, read by the stand-in
     * pipeline.
     */
    public static final String GAME_LIGHT_WITHOUT_SAMPLER = "GameLightWithoutSampler";
    /** The define the stand-in pipeline's shader takes those blocks' light out of the picture by. */
    private static final String STAND_IN_DEFINE = "STAND_IN";
    public static final GpuFormat TARGET_FORMAT = GpuFormat.RGBA8_UNORM;
    /** The define the shaders pick their mode by. */
    private static final String SHAPING_DEFINE = "SHAPING";
    /** The define giving the shaders the room in the uniform blocks, as {@link LightBlocks#MAX_LIGHTS}. */
    private static final String MAX_LIGHTS_DEFINE = "MAX_LIGHTS";
    /**
     * Light screened into the headroom the surface has left: out = 1 - (1 - scene) * (1 - light), so overlapping
     * lights brighten towards white, in any order, and never past it, where adding them blew the picture out.
     */
    private static final BlendFunction SCREENED = new BlendFunction(BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_COLOR);
    /** The shaders, the vertex and the fragment shader under the same name. */
    private static final Identifier SHADER = Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "core/depth_lights");
    /**
     * What every mode binds of its own: the four uniform blocks, the depth, the scene's copy and the visibility
     * volumes.
     */
    private static final BindGroupLayout LIGHTS_LAYOUT = BindGroupLayout.builder()
        .withUniform(FRAME_UNIFORM, UniformType.UNIFORM_BUFFER)
        .withUniform(LIGHTS_UNIFORM, UniformType.UNIFORM_BUFFER)
        .withUniform(QUAD_UNIFORM, UniformType.UNIFORM_BUFFER)
        .withUniform(SHADOWS_UNIFORM, UniformType.UNIFORM_BUFFER)
        .withUniform(DEPTH_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER)
        .withUniform(SCENE_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER)
        .withUniform(VOLUME_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER)
        .withUniform(TILE_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER)
        .build();
    /** What the shapings reading the game's light bind besides: its lightmap and the grid of it round the camera. */
    private static final BindGroupLayout GAME_LIGHT_LAYOUT = BindGroupLayout.builder()
        .withUniform(LIGHTMAP_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER)
        .withUniform(GAME_LIGHT_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER)
        .build();

    /**
     * What the stand-in pipeline binds besides: the game's light round the camera without the blocks whose own light
     * lights stand in for ({@link StandIns}), a second texture laid out as the first.
     */
    private static final BindGroupLayout STAND_IN_LAYOUT = BindGroupLayout.builder()
        .withUniform(GAME_LIGHT_WITHOUT_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER)
        .build();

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
            .withShaderDefine(MAX_LIGHTS_DEFINE, LightBlocks.MAX_LIGHTS)
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(LIGHTS_LAYOUT);
        if (shaping.readsGameLight()) {
            builder.withBindGroupLayout(GAME_LIGHT_LAYOUT);
        }
        if (standIn) {
            builder.withShaderDefine(STAND_IN_DEFINE).withBindGroupLayout(STAND_IN_LAYOUT);
        }
        Optional<BlendFunction> blended = standIn ? Optional.empty() : Optional.of(blend);
        return builder
            .withColorTargetState(new ColorTargetState(blended, TARGET_FORMAT, ColorTargetState.WRITE_COLOR))
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .build();
    }
}

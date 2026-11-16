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
import dev.luminel.render.ShaderContract.Block;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.resources.Identifier;

/**
 * The render pipelines of the depth renderer: the same shaders
 * ({@code assets/luminel/shaders/core/depth_lights.vsh} and {@code .fsh}), drawing one quad over the part of the
 * screen the lights reach, screened into the main colour target's colour without touching its alpha, or written
 * unblended by the stand-in pipeline. Each takes the game's own projection buffer beside the renderer's uniforms,
 * since the quad is drawn through that projection and the shader inverts it, and a copy of the scene, the game's
 * lightmap and the grid of the game's light round the camera, to grow each light by the share of the headroom the
 * surface had filled and have it take on the surface's own colour. Each reads
 * the lights' visibility volumes too, a texture with linear filtering and an entry for each light in a uniform block of
 * its own, for the shadows of the lights that ask for them. On NeoForge the game compiles them as it loads its shaders,
 * so a broken shader fails loudly at start-up rather than on the first light; Fabric has no such registration, so there
 * they compile as the first light is drawn.
 */
public final class LightPipelines {
    /** The game's own projection of the level, as its shaders name it, which the quad is drawn through. */
    public static final String PROJECTION_UNIFORM = "Projection";
    /** The colour format of the main target, which the pipelines draw into and the renderer checks before drawing. */
    public static final GpuFormat TARGET_FORMAT = GpuFormat.RGBA8_UNORM;
    /**
     * Light screened into the headroom the surface has left: out = 1 - (1 - scene) * (1 - light), so overlapping
     * lights brighten towards white, in any order, and never past it, where adding them blew the picture out.
     */
    private static final BlendFunction SCREENED = new BlendFunction(BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_COLOR);
    /** The shaders, the vertex and the fragment shader under the same name. */
    private static final Identifier SHADER = Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "core/depth_lights");
    /**
     * What both pipelines bind of their own: the four uniform blocks, the depth, the scene's copy and the visibility
     * volumes.
     */
    private static final BindGroupLayout LIGHTS_LAYOUT = BindGroupLayout.builder()
        .withUniform(Block.FRAME.shaderName(), UniformType.UNIFORM_BUFFER)
        .withUniform(Block.LIGHTS.shaderName(), UniformType.UNIFORM_BUFFER)
        .withUniform(Block.QUAD.shaderName(), UniformType.UNIFORM_BUFFER)
        .withUniform(Block.SHADOWS.shaderName(), UniformType.UNIFORM_BUFFER)
        .withUniform(ShaderContract.DEPTH_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER)
        .withUniform(ShaderContract.SCENE_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER)
        .withUniform(ShaderContract.VOLUME_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER)
        .withUniform(ShaderContract.TILE_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER)
        .build();
    /** The game's light, bound besides: its lightmap and the grid of it round the camera. */
    private static final BindGroupLayout GAME_LIGHT_LAYOUT = BindGroupLayout.builder()
        .withUniform(ShaderContract.LIGHTMAP_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER)
        .withUniform(ShaderContract.GAME_LIGHT_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER)
        .build();

    /**
     * What the stand-in pipeline binds besides: the game's light round the camera without the blocks whose own light
     * lights stand in for ({@link StandIns}), a second texture laid out as the first.
     */
    private static final BindGroupLayout STAND_IN_LAYOUT = BindGroupLayout.builder()
        .withUniform(ShaderContract.GAME_LIGHT_WITHOUT_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER)
        .build();

    /** The pipeline drawing the lights, screened into the main colour. */
    private static final RenderPipeline LIGHTS = pipeline(false);
    /**
     * The pipeline for a frame with a light standing in for its block's game light. It writes the
     * finished colour unblended, the lights screened in the shader into the scene with that game light taken out, as
     * no blend can darken what it is screened into.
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
            .withShaderDefine(ShaderContract.MAX_LIGHTS_DEFINE, LightBlocks.MAX_LIGHTS)
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(LIGHTS_LAYOUT);
        builder.withBindGroupLayout(GAME_LIGHT_LAYOUT);
        if (standIn) {
            builder.withShaderDefine(ShaderContract.STAND_IN_DEFINE).withBindGroupLayout(STAND_IN_LAYOUT);
        }
        Optional<BlendFunction> blended = standIn ? Optional.empty() : Optional.of(SCREENED);
        return builder
            .withColorTargetState(new ColorTargetState(blended, TARGET_FORMAT, ColorTargetState.WRITE_COLOR))
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .build();
    }
}

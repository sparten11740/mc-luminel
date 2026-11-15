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
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.resources.Identifier;

/**
 * The render pipelines of the depth renderer, one for each shaping mode: the same full-screen fragment shader
 * ({@code assets/luminel/shaders/core/depth_lights.fsh}) compiled with that mode's define, over the game's own
 * screen-triangle vertex shader, blended into the main colour target's colour without touching its alpha. Each takes
 * the game's own projection buffer beside the renderer's uniforms, since the shader inverts that projection. On
 * NeoForge the game compiles them as it loads its shaders, so a broken shader fails loudly at start-up rather than on
 * the first light; Fabric has no such registration, so there they compile as the first light is drawn.
 */
public final class LightPipelines {
    /** The uniform blocks the renderer fills each frame, as the shader names them: the frame's, and the lights'. */
    public static final String FRAME_UNIFORM = "LuminelFrame";
    public static final String LIGHTS_UNIFORM = "LuminelLights";
    /** The game's projection buffer, as its own include ({@code minecraft:projection.glsl}) names it. */
    public static final String PROJECTION_UNIFORM = "Projection";
    /** The main target's depth, read as a texture. */
    public static final String DEPTH_SAMPLER = "DepthSampler";
    /** A copy of the main target's colour, read by the modes that shape light by what is on screen. */
    public static final String SCENE_SAMPLER = "SceneSampler";
    /** The colour format of the main target, which the pipelines draw into and the renderer checks before drawing. */
    public static final GpuFormat TARGET_FORMAT = GpuFormat.RGBA8_UNORM;
    /** The define the shader picks its mode by. */
    private static final String SHAPING_DEFINE = "SHAPING";
    /** The define giving the shader the room in the uniform block, as {@link DepthLightRenderer#MAX_LIGHTS}. */
    private static final String MAX_LIGHTS_DEFINE = "MAX_LIGHTS";
    /** Light multiplied by what is on screen and added to it: out = scene * light + scene. */
    private static final BlendFunction SCENE_MODULATED = new BlendFunction(BlendFactor.DST_COLOR, BlendFactor.ONE);
    /** What every mode binds of its own: the two uniform blocks and the depth. */
    private static final BindGroupLayout LIGHTS_LAYOUT = BindGroupLayout.builder()
        .withUniform(FRAME_UNIFORM, UniformType.UNIFORM_BUFFER)
        .withUniform(LIGHTS_UNIFORM, UniformType.UNIFORM_BUFFER)
        .withUniform(DEPTH_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER)
        .build();
    /** What the modes reading the scene bind besides. */
    private static final BindGroupLayout SCENE_LAYOUT = BindGroupLayout.builder()
        .withUniform(SCENE_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER)
        .build();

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
            .withShaderDefine(MAX_LIGHTS_DEFINE, DepthLightRenderer.MAX_LIGHTS)
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(LIGHTS_LAYOUT)
            .withColorTargetState(new ColorTargetState(Optional.of(blend), TARGET_FORMAT,
                ColorTargetState.WRITE_COLOR))
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES);
        if (shaping.readsScene()) {
            builder.withBindGroupLayout(SCENE_LAYOUT);
        }
        return builder.build();
    }
}

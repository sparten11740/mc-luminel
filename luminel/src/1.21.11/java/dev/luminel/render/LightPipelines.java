package dev.luminel.render;

//? if <26.1 {
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.luminel.Luminel;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.Identifier;

/**
 * The render pipelines of the depth renderer, one for each shaping mode: the same full-screen fragment shader
 * ({@code assets/luminel/shaders/core/depth_lights.fsh}) compiled with that mode's define, over the game's own
 * screen-triangle vertex shader, blended into the main colour target without touching depth. On NeoForge the game
 * compiles them as it loads its shaders, so a broken shader fails loudly at start-up rather than on the first light;
 * Fabric has no such registration, so there they compile as the first light is drawn.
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
    private static final BlendFunction SCENE_MODULATED = new BlendFunction(SourceFactor.DST_COLOR, DestFactor.ONE);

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
        RenderPipeline.Builder builder = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "pipeline/depth_lights_" + name))
            .withVertexShader("core/screenquad")
            .withFragmentShader(Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "core/depth_lights"))
            .withShaderDefine(SHAPING_DEFINE, shaping.define())
            .withShaderDefine(MAX_LIGHTS_DEFINE, DepthLightRenderer.MAX_LIGHTS)
            .withUniform(PROJECTION_UNIFORM, UniformType.UNIFORM_BUFFER)
            .withUniform(FRAME_UNIFORM, UniformType.UNIFORM_BUFFER)
            .withUniform(LIGHTS_UNIFORM, UniformType.UNIFORM_BUFFER)
            .withSampler(DEPTH_SAMPLER)
            .withBlend(shaping == Shaping.SCENE ? SCENE_MODULATED : BlendFunction.ADDITIVE)
            .withDepthWrite(false)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withColorWrite(true, false)
            .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES);
        if (shaping.readsScene()) {
            builder.withSampler(SCENE_SAMPLER);
        }
        return builder.build();
    }
}
//?}

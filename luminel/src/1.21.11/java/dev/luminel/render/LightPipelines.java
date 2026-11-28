package dev.luminel.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.luminel.Luminel;
import dev.luminel.render.ShaderContract.Block;
import java.util.List;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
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
 * The depth renderer's render pipelines, all made as the class loads and listed together ({@link #all}): NeoForge
 * compiles them as the game loads its shaders, so a broken shader fails at start-up; Fabric compiles them as each is
 * first drawn with. Those drawing Luminel's shaders name the blocks and samplers their version asks for, as it takes
 * them ({@link #samplers}, {@link #read}).
 */
public final class LightPipelines {
    /** The game's own projection of the level, as its shaders name it, which the quad is drawn through. */
    public static final String PROJECTION_UNIFORM = "Projection";
    /** The game's own fog over the level, as its shaders name it, which the lights are fogged by. */
    public static final String FOG_UNIFORM = "Fog";
    //? if >=26.2 {
    /*/^* The colour format of the main target, which the pipelines draw into and the renderer checks before drawing. ^/
    public static final GpuFormat TARGET_FORMAT = GpuFormat.RGBA8_UNORM;
    /^* The colour format of the target the first pass keeps pixels in at half resolution ({@link HalfLightTarget}). ^/
    public static final GpuFormat HALF_FORMAT = GpuFormat.RGBA16_FLOAT;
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
    /** The samplers each pipeline drawing Luminel's shaders reads, which its pass binds. */
    private static final Map<RenderPipeline, Set<String>> SAMPLERS = new IdentityHashMap<>();
    /** The samplers each such pipeline declares unread from 26.2, which its pass binds a fixed texture. */
    private static final Map<RenderPipeline, Set<String>> UNREAD = new IdentityHashMap<>();
    /** The shaders, the vertex and the fragment shader under the same name. */
    private static final Identifier SHADER = Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "core/depth_lights");
    /** The particle vertex shader with the lights, which the game's own particle fragment shader follows. */
    private static final Identifier PARTICLE_SHADER = Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "core/particle");
    /** The fragment shader drawing the hand's lightmap from the game's. */
    private static final Identifier HAND_SHADER = Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "core/hand_light");

    /**
     * The pipelines of the light shader, each with a variant reading partial volumes for a frame drawing one
     * ({@link ShaderContract#PARTIAL_DEFINE}) and one reading side shares too ({@link ShaderContract#WRAPPING_DEFINE}).
     * The pipelines drawing the lights, screened into the main colour.
     */
    private static final Variants LIGHTS = variants("", List.of(), samplers(ShaderContract.samplers(false)));
    /**
     * The pipelines of the sky path, for a frame whose sky's light yields to the lights and with no light standing in:
     * unblended, as the sky's light yielding darkens the scene, which no blend can.
     */
    private static final Variants SKY = variants("_sky", List.of(ShaderContract.SKY_YIELD_DEFINE),
        samplers(ShaderContract.samplers(false)));
    /**
     * The pipelines for a frame with a light standing in for its block's game light: unblended, as their shader takes
     * that game light out of the scene, which no blend can darken.
     */
    private static final Variants STAND_IN = variants("_stand_in", List.of(ShaderContract.STAND_IN_DEFINE),
        samplers(ShaderContract.samplers(true)));
    /** Those for a frame whose lights may show on one surface apart, working a pixel's surface out for each light. */
    private static final Variants STAND_IN_PER_LIGHT = variants("_stand_in_per_light", perLight(List.of()),
        samplers(ShaderContract.samplers(true)));
    /** Those for a frame in which a light standing in still fades, crossing such lights by their fades. */
    private static final Variants STAND_IN_FADING = variants("_stand_in_fading", fading(List.of()),
        samplers(ShaderContract.samplers(true)));
    /** The pipelines of the second pass, screened into the translucent geometry drawn since the first. */
    private static final Variants TRANSLUCENTS = variants("_translucent",
        List.of(ShaderContract.TRANSLUCENT_DEFINE), translucentSamplers(ShaderContract.translucentSamplers()));
    /**
     * The pipelines of the second pass at half the resolution: keeping every other pixel as the first pass's do; and
     * putting them together, screened into the translucent geometry, shading whole the pixels it cannot give, against
     * no marks.
     */
    private static final Variants TRANSLUCENT_HALF = variants("_translucent_half",
        List.of(ShaderContract.TRANSLUCENT_DEFINE, ShaderContract.HALF_LIGHT_DEFINE),
        translucentSamplers(ShaderContract.translucentSamplers()));
    private static final Variants TRANSLUCENT_COMPOSITE = variants("_translucent_composite",
        List.of(ShaderContract.TRANSLUCENT_DEFINE, ShaderContract.HALF_COMPOSITE_DEFINE),
        translucentSamplers(ShaderContract.translucentCompositeSamplers()));
    /**
     * The pipelines of the first pass at half the resolution, plain, by the sky path and standing in: keeping every
     * other pixel of every other row in the half target, all four channels written as they are; putting them together
     * into the main colour, unblended, as that writes each pixel's finished colour, one pipeline for every shader, as
     * it reads no light, volume nor game light, writing the marks' depth, cleared first, every pixel passing; and
     * shading whole, unblended, the pixels it marked, where the quad lies past their mark.
     */
    private static final Variants HALF = variants("_half", List.of(ShaderContract.HALF_LIGHT_DEFINE),
        samplers(ShaderContract.samplers(false)));
    private static final Variants SKY_HALF = variants("_sky_half",
        List.of(ShaderContract.SKY_YIELD_DEFINE, ShaderContract.HALF_LIGHT_DEFINE),
        samplers(ShaderContract.samplers(false)));
    private static final Variants STAND_IN_HALF = variants("_stand_in_half",
        List.of(ShaderContract.STAND_IN_DEFINE, ShaderContract.HALF_LIGHT_DEFINE),
        samplers(ShaderContract.samplers(true)));
    private static final Variants STAND_IN_PER_LIGHT_HALF = variants("_stand_in_per_light_half",
        perLight(List.of(ShaderContract.HALF_LIGHT_DEFINE)), samplers(ShaderContract.samplers(true)));
    private static final Variants STAND_IN_FADING_HALF = variants("_stand_in_fading_half",
        fading(List.of(ShaderContract.HALF_LIGHT_DEFINE)), samplers(ShaderContract.samplers(true)));
    private static final RenderPipeline HALF_COMPOSITE = pipeline("_composite",
        List.of(ShaderContract.HALF_COMPOSITE_DEFINE), samplers(ShaderContract.compositeSamplers(),
            ShaderContract.LIGHTMAP_SAMPLER, ShaderContract.GAME_LIGHT_SAMPLER, ShaderContract.VOLUME_SAMPLER,
            ShaderContract.TILE_SAMPLER, ShaderContract.SURFACE_SAMPLER, ShaderContract.SURFACE_PALETTE_SAMPLER));
    private static final Variants FILL = variants("_fill", List.of(ShaderContract.HALF_FILL_DEFINE),
        samplers(ShaderContract.samplers(false)));
    private static final Variants SKY_FILL = variants("_sky_fill",
        List.of(ShaderContract.SKY_YIELD_DEFINE, ShaderContract.HALF_FILL_DEFINE),
        samplers(ShaderContract.samplers(false)));
    private static final Variants STAND_IN_FILL = variants("_stand_in_fill",
        List.of(ShaderContract.STAND_IN_DEFINE, ShaderContract.HALF_FILL_DEFINE),
        samplers(ShaderContract.samplers(true)));
    private static final Variants STAND_IN_PER_LIGHT_FILL = variants("_stand_in_per_light_fill",
        perLight(List.of(ShaderContract.HALF_FILL_DEFINE)), samplers(ShaderContract.samplers(true)));
    private static final Variants STAND_IN_FADING_FILL = variants("_stand_in_fading_fill",
        fading(List.of(ShaderContract.HALF_FILL_DEFINE)), samplers(ShaderContract.samplers(true)));
    //? if <26.1 {
    /** The pipelines lighting the items in their own target with Fabulous graphics: plain, sky path and standing in. */
    private static final Variants ITEMS = variants("_items", List.of(ShaderContract.ITEMS_DEFINE),
        samplers(ShaderContract.samplers(false)));
    private static final Variants SKY_ITEMS = variants("_sky_items",
        List.of(ShaderContract.SKY_YIELD_DEFINE, ShaderContract.ITEMS_DEFINE),
        samplers(ShaderContract.samplers(false)));
    private static final Variants STAND_IN_ITEMS = variants("_stand_in_items",
        List.of(ShaderContract.STAND_IN_DEFINE, ShaderContract.ITEMS_DEFINE), samplers(ShaderContract.samplers(true)));
    private static final Variants STAND_IN_PER_LIGHT_ITEMS = variants("_stand_in_per_light_items",
        perLight(List.of(ShaderContract.ITEMS_DEFINE)), samplers(ShaderContract.samplers(true)));
    private static final Variants STAND_IN_FADING_ITEMS = variants("_stand_in_fading_items",
        fading(List.of(ShaderContract.ITEMS_DEFINE)), samplers(ShaderContract.samplers(true)));
    //?}
    /**
     * The pipelines drawing mods' quads, faded by the game's fog as its lightning is, by that shader, or unfogged by
     * its position-colour shader.
     */
    private static final RenderPipeline FOGGED_QUADS = makeQuads(true);
    private static final RenderPipeline PLAIN_QUADS = makeQuads(false);
    /**
     * The game's opaque and translucent particle pipelines with Luminel's particle shader, and its opaque one for
     * particles drawn before the frame's lights.
     */
    private static final RenderPipeline OPAQUE_PARTICLES = particles(false, false);
    private static final RenderPipeline TRANSLUCENT_PARTICLES = particles(true, false);
    private static final RenderPipeline PARTICLES_BEFORE_LIGHTS = particles(false, true);
    private static final RenderPipeline HAND_LIGHT = makeHandLight();

    private LightPipelines() {
    }

    /** The pipeline drawing a frame's first pass at full resolution by its shader, reading the volumes as it asks. */
    public static RenderPipeline firstPass(DepthGpu.Shading shading, DepthGpu.VolumeRead reads) {
        return of(shading, LIGHTS, SKY, STAND_IN, STAND_IN_PER_LIGHT, STAND_IN_FADING).pick(reads);
    }

    /** Of the plain, the sky path's, the stand-in and its per-light and fading variants, the frame's shader's. */
    private static Variants of(DepthGpu.Shading shading, Variants plain, Variants sky, Variants standIn,
        Variants perLight, Variants fading) {
        return switch (shading) {
            case PLAIN -> plain;
            case SKY_YIELD -> sky;
            case STAND_IN -> standIn;
            case STAND_IN_PER_LIGHT -> perLight;
            case STAND_IN_FADING -> fading;
        };
    }

    /** The stand-in shader's defines and its per-light variant's, with those given. */
    private static List<String> perLight(List<String> others) {
        List<String> defines = new ArrayList<>(List.of(ShaderContract.STAND_IN_DEFINE,
            ShaderContract.SURFACE_PER_LIGHT_DEFINE));
        defines.addAll(others);
        return defines;
    }

    /** The stand-in shader's defines and its fading variant's, which works a pixel's surface out for each light. */
    private static List<String> fading(List<String> others) {
        List<String> defines = new ArrayList<>(List.of(ShaderContract.STAND_IN_DEFINE,
            ShaderContract.STAND_IN_FADING_DEFINE, ShaderContract.SURFACE_PER_LIGHT_DEFINE));
        defines.addAll(others);
        return defines;
    }

    /** Every pipeline, for NeoForge to register with the game. */
    public static List<RenderPipeline> all() {
        List<RenderPipeline> all = new ArrayList<>(List.of(FOGGED_QUADS, PLAIN_QUADS, OPAQUE_PARTICLES,
            TRANSLUCENT_PARTICLES, PARTICLES_BEFORE_LIGHTS, HAND_LIGHT, HALF_COMPOSITE));
        List<Variants> variants = new ArrayList<>(List.of(LIGHTS, SKY, STAND_IN, STAND_IN_PER_LIGHT, STAND_IN_FADING,
            TRANSLUCENTS, HALF, SKY_HALF, STAND_IN_HALF, STAND_IN_PER_LIGHT_HALF, STAND_IN_FADING_HALF, FILL, SKY_FILL,
            STAND_IN_FILL, STAND_IN_PER_LIGHT_FILL, STAND_IN_FADING_FILL, TRANSLUCENT_HALF, TRANSLUCENT_COMPOSITE));
        //? if <26.1
        variants.addAll(List.of(ITEMS, SKY_ITEMS, STAND_IN_ITEMS, STAND_IN_PER_LIGHT_ITEMS, STAND_IN_FADING_ITEMS));
        variants.forEach(each -> all.addAll(List.of(each.plain(), each.partial(), each.wrapping())));
        return all;
    }

    /**
     * The pipeline drawing a layer of particles with the lights in place of the game's, or null for one it keeps: an
     * opaque layer drawn before the frame's lights by those of the frame before.
     */
    public static RenderPipeline particles(RenderPipeline game, boolean beforeLights) {
        if (game == RenderPipelines.OPAQUE_PARTICLE) {
            return beforeLights ? PARTICLES_BEFORE_LIGHTS : OPAQUE_PARTICLES;
        }
        return game == RenderPipelines.TRANSLUCENT_PARTICLE ? TRANSLUCENT_PARTICLES : null;
    }

    /** Whether a particle pipeline marks the particles it draws as lit already, for the lights' pass to leave. */
    public static boolean marks(RenderPipeline particles) {
        return particles == PARTICLES_BEFORE_LIGHTS;
    }

    /**
     * The game's particle pipeline, opaque or translucent, with Luminel's particle vertex shader and what it reads: the
     * lights' blocks and textures, and for opaque particles drawn before the lights' pass, as from 26.1 or under Iris
     * without a pack, the camera against the frame before's.
     */
    private static RenderPipeline particles(boolean translucent, boolean beforeLights) {
        RenderPipeline.Builder builder = RenderPipeline.builder(RenderPipelines.PARTICLE_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "pipeline/"
                + (translucent ? "translucent" : "opaque") + "_particle" + (beforeLights ? "_before_lights" : "")))
            .withVertexShader(PARTICLE_SHADER)
            .withShaderDefine(ShaderContract.MAX_LIGHTS_DEFINE, LightBlocks.MAX_LIGHTS)
            .withShaderDefine(ShaderContract.PARTIAL_DEFINE)
            .withShaderDefine(ShaderContract.WRAPPING_DEFINE);
        List<String> blocks = new ArrayList<>(Block.LIT_POINTS.stream().map(Block::shaderName).toList());
        if (beforeLights) {
            builder.withShaderDefine(ShaderContract.BEFORE_LIGHTS_DEFINE);
            blocks.add(ShaderContract.PARTICLE_CAMERA_BLOCK);
        }
        read(builder, blocks, ShaderContract.particleSamplers());
        //? if <26.1 {
        if (translucent) {
            builder.withBlend(BlendFunction.TRANSLUCENT);
        }
        //?} else {
        /*builder.withColorTargetState(translucent ? new ColorTargetState(BlendFunction.TRANSLUCENT)
            : ColorTargetState.DEFAULT);
        *///?}
        return named(builder.build(), samplers(ShaderContract.particleSamplers()));
    }

    /** Names the uniform blocks and samplers a pipeline's shader declares, as its version takes them. */
    private static void read(RenderPipeline.Builder builder, List<String> blocks, List<String> samplers) {
        //? if <26.2 {
        blocks.forEach(block -> builder.withUniform(block, UniformType.UNIFORM_BUFFER));
        samplers.forEach(builder::withSampler);
        //?}
        //? if >=26.2 && <26.3 {
        /*BindGroupLayout.Builder bindings = BindGroupLayout.builder();
        blocks.forEach(block -> bindings.withUniform(block, UniformType.UNIFORM_BUFFER));
        samplers.forEach(bindings::withSampler);
        builder.withBindGroupLayout(bindings.build());
        *///?}
        //? if >=26.3 {
        /*BindGroupLayout.Builder bindings = BindGroupLayout.builder();
        blocks.forEach(block -> bindings.withUniform(block, UniformType.UNIFORM_BUFFER));
        samplers.forEach(sampler -> bindings.withUniform(sampler, UniformType.COMBINED_IMAGE_SAMPLER));
        builder.withBindGroupLayout(bindings.build());
        *///?}
    }

    /** The samplers a pipeline drawing Luminel's shaders reads, which its pass binds. */
    public static Set<String> samplers(RenderPipeline pipeline) {
        return SAMPLERS.get(pipeline);
    }

    /**
     * The samplers such a pipeline declares without reading them, from 26.2, which its pass binds a fixed texture, so
     * that none points at a live target, the one drawn into among them.
     */
    public static Set<String> unread(RenderPipeline pipeline) {
        return UNREAD.getOrDefault(pipeline, Set.of());
    }

    /**
     * What a pass hands a sampler its pipeline reads, which must be there: a fault naming both where it is not,
     * before the game's own further on.
     */
    public static <T> T bound(RenderPipeline pipeline, String sampler, T texture) {
        if (texture == null) {
            throw new IllegalStateException(pipeline.getLocation() + " reads " + sampler + ", but nothing was bound");
        }
        return texture;
    }

    /** Notes the samplers a pipeline just built reads and declares unread. */
    private static RenderPipeline named(RenderPipeline pipeline, Samplers samplers) {
        SAMPLERS.put(pipeline, Set.copyOf(samplers.read()));
        UNREAD.put(pipeline, Set.copyOf(samplers.unread()));
        return pipeline;
    }

    /** The pipeline drawing the lightmap the first-person hand is drawn by ({@link HandLight}). */
    public static RenderPipeline handLight() {
        return HAND_LIGHT;
    }

    /**
     * Drawn as the game draws its own lightmap, a triangle over the whole of it by the game's vertex shader, unblended:
     * Luminel's fragment shader with the lights' blocks and textures and the game's lightmap.
     */
    private static RenderPipeline makeHandLight() {
        RenderPipeline.Builder builder = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "pipeline/hand_light"))
            .withVertexShader(Identifier.withDefaultNamespace("core/screenquad"))
            .withFragmentShader(HAND_SHADER)
            .withShaderDefine(ShaderContract.MAX_LIGHTS_DEFINE, LightBlocks.MAX_LIGHTS)
            .withShaderDefine(ShaderContract.PARTIAL_DEFINE)
            .withShaderDefine(ShaderContract.WRAPPING_DEFINE);
        Samplers samplers = samplers(ShaderContract.handSamplers(), ShaderContract.TILE_SAMPLER,
            ShaderContract.GAME_LIGHT_SAMPLER);
        read(builder, Block.LIT_POINTS.stream().map(Block::shaderName).toList(), samplers.declared());
        //? if <26.1 {
        builder.withDepthWrite(false).withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST);
        //?} else
        /*builder.withColorTargetState(ColorTargetState.DEFAULT);*/
        //? if <26.2 {
        return named(builder.withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES).build(),
            samplers);
        //?} else
        /*return named(builder.withPrimitiveTopology(PrimitiveTopology.TRIANGLES).build(), samplers);*/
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

    /**
     * The pipeline of a step of the first pass at half the resolution by the frame's shader, reading the volumes as it
     * asks; the one putting the kept pixels together for every frame.
     */
    public static RenderPipeline half(DepthGpu.Shading shading, DepthGpu.VolumeRead reads, DepthGpu.HalfStep step) {
        return switch (step) {
            case KEEP -> of(shading, HALF, SKY_HALF, STAND_IN_HALF, STAND_IN_PER_LIGHT_HALF, STAND_IN_FADING_HALF)
                .pick(reads);
            case COMPOSITE -> HALF_COMPOSITE;
            case FILL -> of(shading, FILL, SKY_FILL, STAND_IN_FILL, STAND_IN_PER_LIGHT_FILL, STAND_IN_FADING_FILL)
                .pick(reads);
        };
    }

    /** Whether a pipeline keeps every other pixel of every other row, drawing into the half target. */
    public static boolean keepsHalf(RenderPipeline pipeline) {
        return HALF.has(pipeline) || SKY_HALF.has(pipeline) || STAND_IN_HALF.has(pipeline)
            || STAND_IN_PER_LIGHT_HALF.has(pipeline) || STAND_IN_FADING_HALF.has(pipeline)
            || TRANSLUCENT_HALF.has(pipeline);
    }

    /** Whether a pipeline draws against the marks: the one putting the kept pixels together, or one filling them in. */
    public static boolean drawsAgainstMarks(RenderPipeline pipeline) {
        return pipeline == HALF_COMPOSITE || fillsHalf(pipeline);
    }

    /** Whether a pipeline shades whole the pixels the one putting the kept pixels together marked. */
    public static boolean fillsHalf(RenderPipeline pipeline) {
        return FILL.has(pipeline) || SKY_FILL.has(pipeline) || STAND_IN_FILL.has(pipeline)
            || STAND_IN_PER_LIGHT_FILL.has(pipeline) || STAND_IN_FADING_FILL.has(pipeline);
    }

    /** The pipeline of the second pass, over translucent geometry, reading the volumes as the frame asks. */
    public static RenderPipeline translucents(DepthGpu.VolumeRead reads) {
        return TRANSLUCENTS.pick(reads);
    }

    /**
     * The pipelines of the second pass at half the resolution, reading the volumes as the frame asks: the one keeping
     * every other pixel, then the one putting them together, which fills in its own.
     */
    public static List<RenderPipeline> translucentHalf(DepthGpu.VolumeRead reads) {
        return List.of(TRANSLUCENT_HALF.pick(reads), TRANSLUCENT_COMPOSITE.pick(reads));
    }

    /** The samplers of a pipeline of the second pass: those given read, the first pass's surface ones unread. */
    private static Samplers translucentSamplers(List<String> read) {
        return samplers(read, ShaderContract.SCENE_SAMPLER, ShaderContract.LIGHTMAP_SAMPLER,
            ShaderContract.GAME_LIGHT_SAMPLER, ShaderContract.SURFACE_SAMPLER, ShaderContract.SURFACE_PALETTE_SAMPLER);
    }
    //? if <26.1 {

    /** The pipeline lighting the items in their own target by the frame's shader, reading the volumes as it asks. */
    public static RenderPipeline items(DepthGpu.Shading shading, DepthGpu.VolumeRead reads) {
        return of(shading, ITEMS, SKY_ITEMS, STAND_IN_ITEMS, STAND_IN_PER_LIGHT_ITEMS, STAND_IN_FADING_ITEMS)
            .pick(reads);
    }
    //?}

    /** The samplers a pipeline's shader reads, and those it declares unread, which it names from 26.2. */
    private record Samplers(List<String> read, List<String> unread) {
        /** Those the pipeline names, as its version asks. */
        List<String> declared() {
            List<String> declared = new ArrayList<>(read);
            declared.addAll(unread);
            return declared;
        }
    }

    /**
     * A pipeline's samplers: those its shader reads, and from 26.2, whose Vulkan refuses a pipeline without one its
     * shader declares, those it declares unread; OpenGL drops those from the program and warns of each named.
     */
    private static Samplers samplers(List<String> read, String... unread) {
        //? if <26.2 {
        return new Samplers(read, List.of());
        //?} else
        /*return new Samplers(read, List.of(unread));*/
    }

    /** A pipeline of the light shader, its variant reading partial volumes, and that reading side shares too. */
    private record Variants(RenderPipeline plain, RenderPipeline partial, RenderPipeline wrapping) {
        /** The one for a frame reading the volumes so. */
        RenderPipeline pick(DepthGpu.VolumeRead reads) {
            return switch (reads) {
                case PLAIN -> plain;
                case PARTIAL -> partial;
                case WRAPPING -> wrapping;
            };
        }

        /** Whether a pipeline is one of these. */
        boolean has(RenderPipeline pipeline) {
            return pipeline == plain || pipeline == partial || pipeline == wrapping;
        }
    }

    /**
     * The pipelines of the light shader's variant the defines name: plain, with the partial volumes' define, and with
     * the side shares' beside it.
     */
    private static Variants variants(String suffix, List<String> defines, Samplers samplers) {
        List<String> partial = new ArrayList<>(defines);
        partial.add(ShaderContract.PARTIAL_DEFINE);
        List<String> wrapping = new ArrayList<>(partial);
        wrapping.add(ShaderContract.WRAPPING_DEFINE);
        return new Variants(pipeline(suffix, defines, samplers), pipeline(suffix + "_partial", partial, samplers),
            pipeline(suffix + "_wrapping", wrapping, samplers));
    }

    /**
     * A pipeline of the light shader's variant the defines name, or of its plain one: screened, but unblended where its
     * shader writes the finished colour, as the stand-ins', the sky path's, the first pass's composite's and the fill's
     * do; a pass keeping pixels at half the resolution writes alpha too, into the half target's format; the first
     * pass's composite writes the marks' depth, every pixel passing, and the fill passes where the quad lies past a
     * mark; the second pass's composite, screened, draws against no marks.
     */
    private static RenderPipeline pipeline(String suffix, List<String> defines, Samplers samplers) {
        boolean kept = defines.contains(ShaderContract.HALF_LIGHT_DEFINE);
        boolean marks = defines.contains(ShaderContract.HALF_COMPOSITE_DEFINE)
            && !defines.contains(ShaderContract.TRANSLUCENT_DEFINE);
        boolean fills = defines.contains(ShaderContract.HALF_FILL_DEFINE);
        boolean screened = !kept && !marks && !fills && !defines.contains(ShaderContract.STAND_IN_DEFINE)
            && !defines.contains(ShaderContract.SKY_YIELD_DEFINE);
        RenderPipeline.Builder builder = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "pipeline/depth_lights" + suffix))
            .withVertexShader(SHADER)
            .withFragmentShader(SHADER)
            .withShaderDefine(ShaderContract.MAX_LIGHTS_DEFINE, LightBlocks.MAX_LIGHTS);
        defines.forEach(builder::withShaderDefine);
        bind(builder, samplers.declared());
        //? if <26.1 {
        if (screened) {
            builder.withBlend(SCREENED);
        } else {
            builder.withoutBlend();
        }
        builder.withDepthWrite(marks)
            .withDepthTestFunction(marks ? DepthTestFunction.LEQUAL_DEPTH_TEST
                : fills ? DepthTestFunction.GREATER_DEPTH_TEST : DepthTestFunction.NO_DEPTH_TEST)
            .withColorWrite(true, kept);
        //?}
        //? if >=26.1 && <26.2 {
        /*builder.withColorTargetState(new ColorTargetState(screened ? Optional.of(SCREENED) : Optional.empty(),
            kept ? ColorTargetState.WRITE_ALL : ColorTargetState.WRITE_COLOR));
        *///?}
        //? if >=26.2 {
        /*builder.withColorTargetState(new ColorTargetState(screened ? Optional.of(SCREENED) : Optional.empty(),
            kept ? HALF_FORMAT : TARGET_FORMAT, kept ? ColorTargetState.WRITE_ALL : ColorTargetState.WRITE_COLOR));
        *///?}
        //? if >=26.1 {
        /*if (marks || fills) {
            builder.withDepthStencilState(new DepthStencilState(marks ? CompareOp.ALWAYS_PASS : CompareOp.GREATER_THAN,
                marks));
        }
        *///?}
        return named(builder.build(), samplers);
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

    /** Names what a pipeline binds: the game's projection and fog, then the uniform blocks and its samplers. */
    private static void bind(RenderPipeline.Builder builder, List<String> samplers) {
        List<String> blocks = new ArrayList<>();
        //? if <26.3 {
        blocks.addAll(List.of(PROJECTION_UNIFORM, FOG_UNIFORM));
        //?} else
        /*builder.withBindGroupLayout(BindGroupLayouts.PROJECTION).withBindGroupLayout(BindGroupLayouts.FOG);*/
        Block.WITHOUT_SHIPS.forEach(block -> blocks.add(block.shaderName()));
        read(builder, blocks, samplers);
        //? if <26.2 {
        builder.withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES);
        //?} else
        /*builder.withPrimitiveTopology(PrimitiveTopology.TRIANGLES);*/
    }
}

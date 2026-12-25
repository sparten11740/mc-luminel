package dev.luminel.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.luminel.Luminel;
import dev.luminel.render.ShaderContract.Block;
import java.util.List;
import java.util.ArrayList;
import java.util.EnumMap;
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
 * The depth renderer's pipelines, registered together ({@link #all}) so the game loads them with its shaders.
 * Those drawing Luminel's shaders name the blocks and samplers their version asks for, as it takes them
 * ({@link #samplers}, {@link #read}).
 */
public final class LightPipelines {
    /** The game's own projection of the level, as its shaders name it, which the quad is drawn through. */
    public static final String PROJECTION_UNIFORM = "Projection";
    /** The game's own fog over the level, as its shaders name it, which the lights are fogged by. */
    public static final String FOG_UNIFORM = "Fog";
    //? if >=26.2 {
    /*/^* The color format of the main target, which the pipelines draw into and the renderer checks before drawing. ^/
    public static final GpuFormat TARGET_FORMAT = GpuFormat.RGBA8_UNORM;
    /^* The color format of the target the first pass keeps pixels in at half resolution ({@link HalfLightTarget}). ^/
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
    /** The lights' beams in the air, added up in a target of their own. */
    //? if <26.2 {
    private static final BlendFunction ADDED = new BlendFunction(SourceFactor.ONE, DestFactor.ONE);
    //?} else
    /*private static final BlendFunction ADDED = new BlendFunction(BlendFactor.ONE, BlendFactor.ONE);*/
    /** Colors times their alpha laid over the picture: alpha hides what lies behind, and none of it only adds. */
    //? if <26.2 {
    private static final BlendFunction PREMULTIPLIED =
        new BlendFunction(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
    //?} else {
    /*private static final BlendFunction PREMULTIPLIED =
        new BlendFunction(BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_ALPHA);
    *///?}
    /** The samplers each pipeline drawing Luminel's shaders reads, which its pass binds. */
    private static final Map<RenderPipeline, Set<String>> SAMPLERS = new IdentityHashMap<>();
    /** The samplers each such pipeline declares unread from 26.2, which its pass binds the white texel. */
    private static final Map<RenderPipeline, Set<String>> UNREAD = new IdentityHashMap<>();
    /** The shaders, the vertex and the fragment shader under the same name. */
    private static final Identifier SHADER = Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "core/depth_lights");
    /** The particle vertex shader with the lights, which the game's own particle fragment shader follows. */
    private static final Identifier PARTICLE_SHADER = Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "core/particle");
    /** The fragment shader of pieces of blocks and items, which show strong light as the wall they came from does. */
    private static final Identifier PIECE_SHADER = Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "core/piece");
    /** The fragment shader drawing the hand's lightmap from the game's. */
    private static final Identifier HAND_SHADER = Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "core/hand_light");
    /** The shaders of mods' quads, the vertex and the fragment shader under the same name. */
    private static final Identifier QUADS_SHADER = Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "core/lit_quads");
    /** The texture mods' quads sample, named as the game's shaders name theirs. */
    public static final String QUADS_SAMPLER = "Sampler0";
    /** The vertex shader of the passes drawing the lights' beams in the air. */
    private static final Identifier HAZE_QUAD_SHADER = Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "core/haze");
    /** The define of mods' quads drawn unfogged. */
    private static final String UNFOGGED_DEFINE = "UNFOGGED";

    /**
     * The pipelines of the light shader's first pass, by the frame's shader ({@link DepthGpu.Shading}), each with a
     * variant reading partial volumes for a frame drawing one ({@link ShaderContract#PARTIAL_DEFINE}) and one reading
     * side shares too ({@link ShaderContract#WRAPPING_DEFINE}): the plain one's screened into the main color, the
     * others unblended, as the sky's light yielding and a stand-in's block's light taken out darken the scene, which no
     * blend can.
     */
    private static final Map<DepthGpu.Shading, Variants> FIRST = byShading("", List.of());
    /** The pipelines of the second pass, screened into the translucent geometry drawn since the first. */
    private static final Variants TRANSLUCENTS = variants("_translucent",
        List.of(ShaderContract.TRANSLUCENT_DEFINE), translucentSamplers(ShaderContract.translucentSamplers()),
        Marks.NONE);
    /**
     * The pipelines of the second pass at only some pixels: keeping them as the first pass's do; and
     * putting them together, screened into the translucent geometry, shading whole the pixels it cannot give, against
     * no marks.
     */
    private static final Variants TRANSLUCENT_HALF = variants("_translucent_half",
        List.of(ShaderContract.TRANSLUCENT_DEFINE, ShaderContract.HALF_LIGHT_DEFINE),
        translucentSamplers(ShaderContract.translucentSamplers()), Marks.NONE);
    private static final Variants TRANSLUCENT_COMPOSITE = variants("_translucent_composite",
        List.of(ShaderContract.TRANSLUCENT_DEFINE, ShaderContract.HALF_COMPOSITE_DEFINE),
        translucentSamplers(ShaderContract.translucentCompositeSamplers()), Marks.NONE);
    /**
     * The pipelines of the first pass at only some pixels, by the frame's shader: keeping the light detail's pixels
     * ({@link LightDetail}) in the half target, all four channels written as they are; putting them together into the
     * main color, unblended, as that writes each pixel's finished color, the same for every shader, as it reads
     * no light's place, volume nor game light, lean or letting go a light's own block's pixels too
     * ({@link ShaderContract#OWN_SKIP_DEFINE}), writing the marks' depth, cleared first, every pixel passing; and
     * shading whole, unblended, the pixels it marked, where the quad lies past their mark.
     */
    private static final Map<DepthGpu.Shading, Variants> HALF = byShading("_half",
        List.of(ShaderContract.HALF_LIGHT_DEFINE));
    private static final RenderPipeline HALF_COMPOSITE = composite(false);
    private static final RenderPipeline OWN_SKIP_COMPOSITE = composite(true);
    private static final Map<DepthGpu.Shading, Variants> FILL = byShading("_fill",
        List.of(ShaderContract.HALF_FILL_DEFINE));
    /**
     * The pipelines of a first pass split by distance ({@link DepthGpu.Pass#split}), by the frame's shader, unblended:
     * its once variant's, its quad nearer, writing the marks' depth where
     * it draws, every pixel passing; and its per-light variant's, where its quad lies short of every mark, writing
     * none; each whole and keeping only some pixels, as {@link #HALF}'s.
     */
    private static final Map<DepthGpu.Shading, Variants> NEAR = splitFamily(true, "_near", List.of());
    private static final Map<DepthGpu.Shading, Variants> FAR = splitFamily(false, "_far", List.of());
    private static final Map<DepthGpu.Shading, Variants> HALF_NEAR = splitFamily(true, "_half_near",
        List.of(ShaderContract.HALF_LIGHT_DEFINE));
    private static final Map<DepthGpu.Shading, Variants> HALF_FAR = splitFamily(false, "_half_far",
        List.of(ShaderContract.HALF_LIGHT_DEFINE));
    //? if <26.1 {
    /** The pipelines lighting the items in their own target with Fabulous graphics, by the frame's shader. */
    private static final Map<DepthGpu.Shading, Variants> ITEMS = byShading("_items",
        List.of(ShaderContract.ITEMS_DEFINE));
    //?}
    /** The pipelines drawing mods' quads, faded by the game's fog as its lightning is, or unfogged. */
    private static final RenderPipeline FOGGED_QUADS = makeQuads(true);
    private static final RenderPipeline PLAIN_QUADS = makeQuads(false);
    /**
     * The game's opaque and translucent particle pipelines with Luminel's particle shader, and its opaque one for
     * particles drawn before the frame's lights; and each for pieces of blocks and items.
     */
    private static final RenderPipeline OPAQUE_PARTICLES = particles(false, false, false);
    private static final RenderPipeline TRANSLUCENT_PARTICLES = particles(true, false, false);
    private static final RenderPipeline PARTICLES_BEFORE_LIGHTS = particles(false, true, false);
    private static final RenderPipeline OPAQUE_PIECES = particles(false, false, true);
    private static final RenderPipeline TRANSLUCENT_PIECES = particles(true, false, true);
    private static final RenderPipeline PIECES_BEFORE_LIGHTS = particles(false, true, true);
    private static final RenderPipeline HAND_LIGHT = makeHandLight();
    /** The pipelines of the lights' beams in the air ({@link Haze}): depths, plain beams, rich ones and the picture. */
    static final RenderPipeline HAZE_DEPTHS = haze("haze_depths", "haze_depths", null, List.of(Block.HAZE),
        List.of(ShaderContract.DEPTH_SAMPLER, ShaderContract.DEPTH_BEFORE_SAMPLER));
    static final RenderPipeline HAZE = haze("haze", "haze", ADDED, Block.HAZE_BEAMS,
        List.of(ShaderContract.HAZE_DEPTH_SAMPLER, ShaderContract.VOLUME_SAMPLER), ShaderContract.PARTIAL_DEFINE);
    static final RenderPipeline HAZE_RICH = haze("haze_rich", "haze", ADDED, Block.HAZE_BEAMS,
        List.of(ShaderContract.HAZE_DEPTH_SAMPLER, ShaderContract.VOLUME_SAMPLER, ShaderContract.MASK_SAMPLER),
        ShaderContract.MASKS_DEFINE, ShaderContract.PARTIAL_DEFINE);
    static final RenderPipeline HAZE_PICTURE = haze("haze_composite", "haze_composite", SCREENED, List.of(Block.HAZE),
        List.of(ShaderContract.HAZE_SAMPLER, ShaderContract.HAZE_DEPTH_SAMPLER, ShaderContract.DEPTH_SAMPLER,
            ShaderContract.DEPTH_BEFORE_SAMPLER));
    /** The picture's by its alpha, which from 26.3 says how opaque what lies before the beams is. */
    static final RenderPipeline HAZE_BY_ALPHA = haze("haze_by_alpha", "haze_composite", SCREENED, List.of(Block.HAZE),
        List.of(ShaderContract.HAZE_SAMPLER, ShaderContract.HAZE_DEPTH_SAMPLER, ShaderContract.DEPTH_SAMPLER,
            ShaderContract.DEPTH_BEFORE_SAMPLER, ShaderContract.PICTURE_SAMPLER), ShaderContract.HAZE_ALPHA_DEFINE);
    //? if >=26.3 {
    /*/^* Those emptying the picture's alpha and filling it again. ^/
    static final RenderPipeline ALPHA_EMPTIED =
        alpha("alpha_emptied", new BlendFunction(BlendFactor.ZERO, BlendFactor.ZERO));
    static final RenderPipeline ALPHA_FILLED = alpha("alpha_filled", null);
    *///?}

    private LightPipelines() {
    }

    /**
     * The pipelines drawing lights through their masks in that form, in the order drawn, none among {@link #all}: at
     * only some pixels the first pass's own composite comes before the last, as it reads no light.
     */
    static List<RenderPipeline> masked(DepthGpu.Masked form) {
        DepthGpu.Shading shading = form.shading();
        if (shading == null) {
            return form.half() ? List.of(TRANSLUCENT_HALF.masked(), TRANSLUCENT_COMPOSITE.masked())
                : List.of(TRANSLUCENTS.masked());
        }
        return form.half() ? List.of(HALF.get(shading).masked(), FILL.get(shading).masked())
            : List.of(FIRST.get(shading).masked());
    }

    /** The pipeline drawing a frame's first pass at full resolution by its shader, reading the volumes as it asks. */
    public static RenderPipeline firstPass(DepthGpu.Shading shading, DepthGpu.VolumeRead reads) {
        return FIRST.get(shading).pick(reads);
    }

    /**
     * The light shader's pipelines in a form, the defines given, for each shader of the first pass: its program's name
     * and defines before the form's, reading the second grid only standing in.
     */
    private static Map<DepthGpu.Shading, Variants> byShading(String form, List<String> formDefines) {
        Map<DepthGpu.Shading, Variants> family = new EnumMap<>(DepthGpu.Shading.class);
        for (DepthGpu.Shading shading : DepthGpu.Shading.values()) {
            family.put(shading, inForm(shading, form, formDefines, marksOf(formDefines)));
        }
        return family;
    }

    /**
     * The pipelines of a frame split by distance in a form, by the shader of the frame's first pass, a per-light
     * stand-in variant: drawing its pixels near the camera by its once variant, or the rest by itself.
     */
    private static Map<DepthGpu.Shading, Variants> splitFamily(boolean near, String form, List<String> formDefines) {
        Map<DepthGpu.Shading, Variants> family = new EnumMap<>(DepthGpu.Shading.class);
        for (DepthGpu.Shading shading : DepthGpu.Shading.values()) {
            if (shading.standsIn() && shading.once() != shading) {
                family.put(shading, inForm(near ? shading.once() : shading, form, formDefines,
                    near ? Marks.WRITTEN : Marks.SHORT_OF));
            }
        }
        return family;
    }

    /** A shader's pipelines in a form, meeting the marks so. */
    private static Variants inForm(DepthGpu.Shading shading, String form, List<String> formDefines, Marks marks) {
        return variants(shading.program + form, defines(shading, formDefines),
            samplers(ShaderContract.samplers(shading.standsIn())), marks);
    }

    private static List<String> defines(DepthGpu.Shading shading, List<String> formDefines) {
        List<String> defines = new ArrayList<>(shading.defines);
        defines.addAll(formDefines);
        // The sky and stand-ins already write the finished color, so their fill can share the whole shader.
        // Only a screened shader must do the blend itself when filling behind the marks.
        if (shading.writesColor()) {
            defines.remove(ShaderContract.HALF_FILL_DEFINE);
        }
        return defines;
    }

    /** Whether a pipeline is one of a family's. */
    private static boolean among(Map<DepthGpu.Shading, Variants> family, RenderPipeline pipeline) {
        for (Variants variants : family.values()) {
            if (variants.has(pipeline)) {
                return true;
            }
        }
        return false;
    }

    /** Every pipeline, for each loader to register with the game. */
    public static List<RenderPipeline> all() {
        List<RenderPipeline> all = new ArrayList<>(List.of(FOGGED_QUADS, PLAIN_QUADS, OPAQUE_PARTICLES,
            TRANSLUCENT_PARTICLES, PARTICLES_BEFORE_LIGHTS, OPAQUE_PIECES, TRANSLUCENT_PIECES, PIECES_BEFORE_LIGHTS,
            HAND_LIGHT, HALF_COMPOSITE, OWN_SKIP_COMPOSITE));
        List<Variants> variants = new ArrayList<>(List.of(TRANSLUCENTS, TRANSLUCENT_HALF, TRANSLUCENT_COMPOSITE));
        for (Map<DepthGpu.Shading, Variants> family : List.of(FIRST, HALF, FILL, NEAR, FAR, HALF_NEAR, HALF_FAR)) {
            variants.addAll(family.values());
        }
        variants.forEach(each -> all.addAll(each.unmasked()));
        return all;
    }

    /**
     * The pipeline drawing a layer of particles with the lights in place of the game's, or null for one it keeps: an
     * opaque layer drawn before the frame's lights by those of the frame before, one of {@code pieces} of blocks and
     * items by the pipelines of those.
     */
    public static RenderPipeline particles(RenderPipeline game, boolean beforeLights, boolean pieces) {
        //? if >=26.4 {
        /*RenderPipeline opaque = PipelineLayouts.particle(false);
        RenderPipeline translucent = PipelineLayouts.particle(true);
        *///?} else {
        RenderPipeline opaque = RenderPipelines.OPAQUE_PARTICLE;
        RenderPipeline translucent = RenderPipelines.TRANSLUCENT_PARTICLE;
        //?}
        if (game == translucent) {
            return pieces ? TRANSLUCENT_PIECES : TRANSLUCENT_PARTICLES;
        }
        if (game != opaque) {
            return null;
        }
        if (beforeLights) {
            return pieces ? PIECES_BEFORE_LIGHTS : PARTICLES_BEFORE_LIGHTS;
        }
        return pieces ? OPAQUE_PIECES : OPAQUE_PARTICLES;
    }

    /** Whether a particle pipeline marks the particles it draws as lit already, for the lights' pass to leave. */
    public static boolean marks(RenderPipeline particles) {
        return particles == PARTICLES_BEFORE_LIGHTS || particles == PIECES_BEFORE_LIGHTS;
    }

    /**
     * The game's particle pipeline, opaque or translucent, with Luminel's particle vertex shader and what it reads: the
     * lights' blocks and textures, and for opaque particles drawn before the lights' pass, as from 26.1 or under Iris
     * without a pack, the camera against the frame before's; with the fragment shader of {@code pieces} for those.
     */
    private static RenderPipeline particles(boolean translucent, boolean beforeLights, boolean pieces) {
        //? if >=26.4 {
        /*RenderPipeline.Builder builder = PipelineLayouts.particleBuilder(translucent)
        *///?} else
        RenderPipeline.Builder builder = RenderPipeline.builder(RenderPipelines.PARTICLE_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "pipeline/"
                + (translucent ? "translucent" : "opaque") + (pieces ? "_piece" : "_particle")
                + (beforeLights ? "_before_lights" : "")))
            .withVertexShader(PARTICLE_SHADER)
            .withShaderDefine(ShaderContract.MAX_LIGHTS_DEFINE, LightBlocks.MAX_LIGHTS)
            .withShaderDefine(ShaderContract.PARTIAL_DEFINE)
            .withShaderDefine(ShaderContract.WRAPPING_DEFINE);
        List<String> blocks = new ArrayList<>(Block.LIT_POINTS.stream().map(Block::shaderName).toList());
        if (beforeLights) {
            builder.withShaderDefine(ShaderContract.BEFORE_LIGHTS_DEFINE);
            blocks.add(ShaderContract.PARTICLE_CAMERA_BLOCK);
        }
        if (pieces) {
            builder.withShaderDefine(ShaderContract.PIECES_DEFINE).withFragmentShader(PIECE_SHADER);
        }
        read(builder, blocks, ShaderContract.particleShaderSamplers());
        //? if <26.1 {
        if (translucent) {
            builder.withBlend(BlendFunction.TRANSLUCENT);
        }
        //?} else {
        /*builder.withColorTargetState(translucent ? new ColorTargetState(BlendFunction.TRANSLUCENT)
            : ColorTargetState.DEFAULT);
        *///?}
        return named(builder.build(), samplers(ShaderContract.particleShaderSamplers()));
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
     * The samplers such a pipeline declares without reading them, from 26.2, which its pass binds the white texel, so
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

    /**
     * A pipeline of the beams' by its fragment shader, blended so or not at all, drawing its quads through the game's
     * projection against no depth, and leaving the picture's alpha as it is. None is among {@link #all}, so the game
     * compiles them only as a beam is first drawn.
     */
    private static RenderPipeline haze(String name, String shader, BlendFunction blend, List<Block> blocks,
        List<String> read, String... defines) {
        RenderPipeline.Builder builder = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "pipeline/" + name))
            .withVertexShader(HAZE_QUAD_SHADER)
            .withFragmentShader(Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "core/" + shader))
            .withShaderDefine(ShaderContract.MAX_LIGHTS_DEFINE, LightBlocks.MAX_LIGHTS);
        List.of(defines).forEach(builder::withShaderDefine);
        List<String> uniforms = new ArrayList<>(List.of(PROJECTION_UNIFORM));
        if (blocks.contains(Block.LIGHTS)) {
            uniforms.add(FOG_UNIFORM);
        }
        blocks.forEach(block -> uniforms.add(block.shaderName()));
        Samplers samplers = blocks.contains(Block.LIGHTS)
            ? samplers(read, ShaderContract.TILE_SAMPLER, ShaderContract.GAME_LIGHT_SAMPLER) : samplers(read);
        read(builder, uniforms, samplers.declared());
        //? if <26.1 {
        if (blend == null) {
            builder.withoutBlend();
        } else {
            builder.withBlend(blend);
        }
        builder.withDepthWrite(false).withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withColorWrite(true, blend != SCREENED);
        //?} else if >=26.2 && <26.4 {
        /*builder.withColorTargetState(new ColorTargetState(Optional.ofNullable(blend),
            blend == SCREENED ? TARGET_FORMAT : HALF_FORMAT,
            blend == SCREENED ? ColorTargetState.WRITE_COLOR : ColorTargetState.WRITE_ALL));
        *///?} else {
        /*builder.withColorTargetState(new ColorTargetState(Optional.ofNullable(blend),
            blend == SCREENED ? ColorTargetState.WRITE_COLOR : ColorTargetState.WRITE_ALL));
        *///?}
        //? if <26.2 {
        builder.withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES);
        //?} else
        /*builder.withPrimitiveTopology(PrimitiveTopology.TRIANGLES);*/
        return named(builder.build(), samplers);
    }

    //? if >=26.3 {
    /*/^* A pipeline writing the picture's alpha alone, 1 but for the blend, by the game's triangle over all of it. ^/
    private static RenderPipeline alpha(String name, BlendFunction blend) {
        RenderPipeline.Builder builder = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "pipeline/" + name))
            .withVertexShader(Identifier.withDefaultNamespace("core/screenquad"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "core/alpha"))
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES);
        //? if <26.4 {
        builder.withColorTargetState(new ColorTargetState(Optional.ofNullable(blend), TARGET_FORMAT,
            ColorTargetState.WRITE_ALPHA));
        //?} else {
        /^builder.withColorTargetState(
            new ColorTargetState(Optional.ofNullable(blend), ColorTargetState.WRITE_ALPHA));
        ^///?}
        return named(builder.build(), samplers(List.of()));
    }

    *///?}
    /** The pipeline drawing mods' quads, faded by the game's fog or not. */
    public static RenderPipeline quads(boolean fogged) {
        return fogged ? FOGGED_QUADS : PLAIN_QUADS;
    }

    /**
     * Luminel's quad shader through the game's projection, model-view matrix and fog, sampling a texture: depth tested
     * as the level's is and never written, both sides drawn, alpha left as the picture has it.
     */
    private static RenderPipeline makeQuads(boolean fogged) {
        //? if >=26.4 {
        /*RenderPipeline.Builder builder = PipelineLayouts.matricesAndFog()
        *///?} else
        RenderPipeline.Builder builder = RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath(Luminel.MOD_ID,
                "pipeline/lit_quads" + (fogged ? "" : "_unfogged")))
            .withVertexShader(QUADS_SHADER)
            .withFragmentShader(QUADS_SHADER)
            .withCull(false);
        if (!fogged) {
            builder.withShaderDefine(UNFOGGED_DEFINE);
        }
        read(builder, List.of(), List.of(QUADS_SAMPLER));
        //? if <26.2 {
        builder.withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS);
        //?} else {
        /*builder.withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
            .withPrimitiveTopology(PrimitiveTopology.QUADS);
        *///?}
        //? if >=26.4 {
        /*builder.withColorTargetState(new ColorTargetState(Optional.of(PREMULTIPLIED), ColorTargetState.WRITE_COLOR))
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false));
        *///?} else if >=26.2 {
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
     * asks; those putting the kept pixels together the same for every frame.
     */
    public static RenderPipeline half(DepthGpu.Shading shading, DepthGpu.VolumeRead reads, DepthGpu.HalfStep step) {
        return switch (step) {
            case KEEP -> HALF.get(shading).pick(reads);
            case COMPOSITE -> HALF_COMPOSITE;
            case OWN_SKIP_COMPOSITE -> OWN_SKIP_COMPOSITE;
            case FILL -> FILL.get(shading).pick(reads);
        };
    }

    /**
     * The pipeline putting the kept pixels together, lean or letting go a light's own block's pixels too, which reads
     * the surface grid; the first pass's other samplers declared unread.
     */
    private static RenderPipeline composite(boolean ownSkip) {
        List<String> defines = new ArrayList<>(List.of(ShaderContract.HALF_COMPOSITE_DEFINE));
        List<String> unread = new ArrayList<>(List.of(ShaderContract.LIGHTMAP_SAMPLER,
            ShaderContract.STEADY_LIGHTMAP_SAMPLER, ShaderContract.GAME_LIGHT_SAMPLER, ShaderContract.VOLUME_SAMPLER,
            ShaderContract.SURFACE_SAMPLER, ShaderContract.SURFACE_PALETTE_SAMPLER));
        if (ownSkip) {
            defines.add(ShaderContract.OWN_SKIP_DEFINE);
            unread.remove(ShaderContract.SURFACE_SAMPLER);
        }
        return pipeline(ownSkip ? "_own_skip_composite" : "_composite", defines,
            samplers(ShaderContract.compositeSamplers(ownSkip), unread.toArray(String[]::new)), Marks.WRITTEN);
    }

    /**
     * The pipelines of a first pass split by distance, by its shader, a per-light stand-in variant, reading the volumes
     * as it asks: the one drawing its pixels near the camera, then the one drawing the rest; whole or keeping
     * only some pixels.
     */
    public static List<RenderPipeline> split(DepthGpu.Shading shading, DepthGpu.VolumeRead reads, boolean half) {
        return List.of((half ? HALF_NEAR : NEAR).get(shading).pick(reads),
            (half ? HALF_FAR : FAR).get(shading).pick(reads));
    }

    /** Whether a pipeline keeps only some pixels, drawing into the half target, or one of the beams' like it. */
    public static boolean keepsHalf(RenderPipeline pipeline) {
        return among(HALF, pipeline) || TRANSLUCENT_HALF.has(pipeline) || splitsHalf(pipeline)
            || pipeline == HAZE_DEPTHS || pipeline == HAZE || pipeline == HAZE_RICH;
    }

    /** Whether a pipeline draws a frame split by distance at half the resolution, into the half target. */
    private static boolean splitsHalf(RenderPipeline pipeline) {
        return among(HALF_NEAR, pipeline) || among(HALF_FAR, pipeline);
    }

    /**
     * Whether a pipeline draws against marks, the half target's where it keeps pixels there, else the target's: the one
     * putting the kept pixels together, one filling them in, or one of a frame split by distance.
     */
    public static boolean drawsAgainstMarks(RenderPipeline pipeline) {
        return composites(pipeline) || fillsHalf(pipeline) || among(NEAR, pipeline) || among(FAR, pipeline)
            || splitsHalf(pipeline);
    }

    /** Whether a pipeline writes the marks, cleared first: the one putting the kept pixels together, or a near one. */
    public static boolean writesMarks(RenderPipeline pipeline) {
        return composites(pipeline) || among(NEAR, pipeline) || among(HALF_NEAR, pipeline);
    }

    /** Whether a pipeline is one of the first pass's putting the kept pixels together. */
    private static boolean composites(RenderPipeline pipeline) {
        return pipeline == HALF_COMPOSITE || pipeline == OWN_SKIP_COMPOSITE;
    }

    /** Whether a pipeline shades whole the pixels the one putting the kept pixels together marked. */
    public static boolean fillsHalf(RenderPipeline pipeline) {
        return among(FILL, pipeline);
    }

    /** The pipeline of the second pass, over translucent geometry, reading the volumes as the frame asks. */
    public static RenderPipeline translucents(DepthGpu.VolumeRead reads) {
        return TRANSLUCENTS.pick(reads);
    }

    /**
     * The pipelines of the second pass at only some pixels, reading the volumes as the frame asks: the one keeping
     * them, then the one putting them together, which fills in its own.
     */
    public static List<RenderPipeline> translucentHalf(DepthGpu.VolumeRead reads) {
        return List.of(TRANSLUCENT_HALF.pick(reads), TRANSLUCENT_COMPOSITE.pick(reads));
    }

    /** The samplers of a pipeline of the second pass: those given read, the first pass's surface ones unread. */
    private static Samplers translucentSamplers(List<String> read) {
        return samplers(read, ShaderContract.SCENE_SAMPLER, ShaderContract.LIGHTMAP_SAMPLER,
            ShaderContract.STEADY_LIGHTMAP_SAMPLER, ShaderContract.GAME_LIGHT_SAMPLER, ShaderContract.SURFACE_SAMPLER,
            ShaderContract.SURFACE_PALETTE_SAMPLER);
    }
    //? if <26.1 {

    /** Those lighting the items in their own target, which only Fabulous graphics have: none is among {@link #all}. */
    static List<RenderPipeline> items() {
        return ITEMS.values().stream().flatMap(each -> each.unmasked().stream()).toList();
    }

    /** The pipeline lighting the items in their own target by the frame's shader, reading the volumes as it asks. */
    public static RenderPipeline items(DepthGpu.Shading shading, DepthGpu.VolumeRead reads) {
        return ITEMS.get(shading).pick(reads);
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

    /**
     * A pipeline of the light shader, its variant reading partial volumes, that reading side shares too, and that one
     * drawing lights through their masks.
     */
    private record Variants(RenderPipeline plain, RenderPipeline partial, RenderPipeline wrapping,
        RenderPipeline masked) {
        /** The one for a frame without masks reading the volumes so. */
        RenderPipeline pick(DepthGpu.VolumeRead reads) {
            return switch (reads) {
                case PLAIN -> plain;
                case PARTIAL -> partial;
                case WRAPPING -> wrapping;
            };
        }

        List<RenderPipeline> unmasked() {
            return List.of(plain, partial, wrapping);
        }

        /** Whether a pipeline is one of these. */
        boolean has(RenderPipeline pipeline) {
            return pipeline == plain || pipeline == partial || pipeline == wrapping || pipeline == masked;
        }
    }

    /**
     * The pipelines of the light shader's variant the defines name, meeting the marks so: plain, with the partial
     * volumes' define, with the side shares' beside it, and with the masks' beside those, reading their texture too.
     */
    private static Variants variants(String suffix, List<String> defines, Samplers samplers, Marks marks) {
        List<String> partial = new ArrayList<>(defines);
        partial.add(ShaderContract.PARTIAL_DEFINE);
        List<String> wrapping = new ArrayList<>(partial);
        wrapping.add(ShaderContract.WRAPPING_DEFINE);
        List<String> masked = new ArrayList<>(wrapping);
        masked.add(ShaderContract.MASKS_DEFINE);
        List<String> read = new ArrayList<>(samplers.read());
        read.add(ShaderContract.MASK_SAMPLER);
        return new Variants(pipeline(suffix, defines, samplers, marks),
            pipeline(suffix + "_partial", partial, samplers, marks),
            pipeline(suffix + "_wrapping", wrapping, samplers, marks),
            pipeline(suffix + "_wrapping_masked", masked, new Samplers(read, samplers.unread()), marks));
    }

    /** How the first pass's pipelines in a form meet the marks: the fill passes past them, any other has none. */
    private static Marks marksOf(List<String> formDefines) {
        return formDefines.contains(ShaderContract.HALF_FILL_DEFINE) ? Marks.PAST : Marks.NONE;
    }

    /** How a pipeline of the light shader meets the marks' depth, where it draws against them. */
    private enum Marks {
        /** It draws against none. */
        NONE,
        /** It writes them, every pixel passing. */
        WRITTEN,
        /** It passes where the quad lies past a mark. */
        PAST,
        /** It passes where the quad lies short of every mark. */
        SHORT_OF
    }

    /**
     * A pipeline of the light shader's variant the defines name, or of its plain one, meeting the marks so: screened,
     * but unblended where its shader writes the finished color, as the stand-ins', the sky path's, the first pass's
     * composite's and the fill's do; a pass keeping pixels at half the resolution writes alpha too, into the half
     * target's format.
     */
    private static RenderPipeline pipeline(String suffix, List<String> defines, Samplers samplers, Marks marks) {
        boolean kept = defines.contains(ShaderContract.HALF_LIGHT_DEFINE);
        boolean screened = !kept && marks == Marks.NONE && !defines.contains(ShaderContract.STAND_IN_DEFINE)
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
        builder.withDepthWrite(marks == Marks.WRITTEN).withDepthTestFunction(switch (marks) {
            case NONE -> DepthTestFunction.NO_DEPTH_TEST;
            case WRITTEN -> DepthTestFunction.LEQUAL_DEPTH_TEST;
            case PAST -> DepthTestFunction.GREATER_DEPTH_TEST;
            case SHORT_OF -> DepthTestFunction.LESS_DEPTH_TEST;
        }).withColorWrite(true, kept);
        //?}
        //? if >=26.1 && <26.2 || >=26.4 {
        /*builder.withColorTargetState(new ColorTargetState(screened ? Optional.of(SCREENED) : Optional.empty(),
            kept ? ColorTargetState.WRITE_ALL : ColorTargetState.WRITE_COLOR));
        *///?} else if >=26.2 {
        /*builder.withColorTargetState(new ColorTargetState(screened ? Optional.of(SCREENED) : Optional.empty(),
            kept ? HALF_FORMAT : TARGET_FORMAT, kept ? ColorTargetState.WRITE_ALL : ColorTargetState.WRITE_COLOR));
        *///?}
        //? if >=26.1 {
        /*if (marks != Marks.NONE) {
            builder.withDepthStencilState(new DepthStencilState(switch (marks) {
                case PAST -> CompareOp.GREATER_THAN;
                case SHORT_OF -> CompareOp.LESS_THAN;
                default -> CompareOp.ALWAYS_PASS;
            }, marks == Marks.WRITTEN));
        }
        *///?}
        return named(builder.build(), samplers);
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

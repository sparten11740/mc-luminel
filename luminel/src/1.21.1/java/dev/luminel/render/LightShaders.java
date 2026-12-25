package dev.luminel.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.luminel.Luminel;
import dev.luminel.render.ShaderContract.Block;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL31;

/**
 * Luminel's core shaders on 1.21.1, all but mods' quads' reading the lights' uniform blocks ({@link #programs}), loaded
 * by {@link LightShaderLoader} but for the particles', loaded among the game's core shaders. Each is used only if the
 * blocks it reads fit what {@link LightBlocks} writes and it has the projection uniform {@code ProjMat}, which the
 * hand's lightmap draws without. The game gives them no defines, so each variant of the light shader defines its own.
 *
 * <p>The blocks are bound each time the renderer draws ({@link #bindBlocks}), not once: linking a program again sets
 * every block back to binding 0. The blocks' indices are asked of each program once, as the driver's answer makes the
 * CPU wait for it. Veil warns, as each loads, of every block member that is not an array of a kind it knows, which
 * {@link #logWhatVeilWarnsOf} logs for the play tests to fail on.
 */
public final class LightShaders {
    /** No vertex format: the vertex shader places the quad's corners from their vertex numbers alone. */
    //? if >=1.21.1 {
    public static final VertexFormat FORMAT = VertexFormat.builder().build();
    //?} else {
    /*public static final VertexFormat FORMAT = new VertexFormat(com.google.common.collect.ImmutableMap.of());
    *///?}
    /**
     * The suffixes of the first pass's shaders' names after their shader's ({@link DepthGpu.Shading}): by how they
     * read the volumes, in {@link DepthGpu.VolumeRead}'s order; and by form, whole, keeping pixels at half the
     * resolution and filling in those the composite marks.
     */
    private static final List<String> READS = List.of("", "_partial", "_wrapping");
    private static final List<String> FORMS = List.of("", "_half", "_fill");
    /** Where the forms keeping pixels and filling them in stand among the forms. */
    private static final int KEEP_FORM = 1;
    private static final int FILL_FORM = 2;
    /**
     * The first pass's shaders, by shader: the lights' screened into the main color, the sky path's and the stand-in
     * shader's with their variants, drawn unblended ({@code _sky}, {@code _stand_in}, {@code _stand_in_per_light},
     * {@code _stand_in_fading}, {@code _stand_in_fading_per_light}); each reading the volumes plainly, partially, for a
     * frame drawing a partial volume ({@link ShaderContract}), and wrapping, for one drawing a volume whose cells keep
     * side shares ({@code _partial}, {@code _wrapping}); each drawn whole, keeping only the light detail's
     * pixels ({@code _half}) and filling in the pixels the composite marks ({@code _fill}); indexed as
     * {@link #firstPassIndex} says.
     */
    public static final List<ResourceLocation> FIRST_PASS = firstPassShaders();
    /**
     * The shader putting the pixels kept at half the resolution together, one for every first pass, as it reads no
     * light's place, volume nor game light; its variant letting go a light's own block's pixels too
     * ({@link ShaderContract#OWN_SKIP_DEFINE}); and the blocks both read, the frame's and the quad's.
     */
    public static final ResourceLocation COMPOSITE = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID,
        "depth_lights_composite");
    public static final ResourceLocation OWN_SKIP_COMPOSITE = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID,
        "depth_lights_own_skip_composite");
    private static final Set<Block> COMPOSITE_BLOCKS = EnumSet.of(Block.FRAME, Block.QUAD);
    /** The shader of the second pass, screened into the translucent geometry drawn since the first. */
    public static final ResourceLocation TRANSLUCENT = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID,
        "depth_lights_translucent");
    /** It reading partial volumes, for a frame drawing one, and side shares too, for one whose cells keep them. */
    public static final ResourceLocation PARTIAL_TRANSLUCENT = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID,
        "depth_lights_translucent_partial");
    public static final ResourceLocation WRAPPING_TRANSLUCENT = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID,
        "depth_lights_translucent_wrapping");
    /**
     * The second pass's shaders at only some pixels, by how they read the volumes, in {@link DepthGpu.VolumeRead}'s
     * order: keeping the light detail's pixels, and putting them together, screened into the translucent
     * geometry, shading whole the pixels that cannot give; and all of them, as they load.
     */
    private static final List<ResourceLocation> TRANSLUCENT_KEPT = translucentShaders(FORMS.get(KEEP_FORM));
    private static final List<ResourceLocation> TRANSLUCENT_COMPOSITES = translucentShaders("_composite");
    public static final List<ResourceLocation> TRANSLUCENT_HALF = Stream.concat(TRANSLUCENT_KEPT.stream(),
        TRANSLUCENT_COMPOSITES.stream()).toList();
    /** The game's particle shader with the lights added to each particle's light. */
    public static final ResourceLocation PARTICLES = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID, "particle");
    /** It for pieces of blocks and items, which show strong light as the wall they came from does. */
    public static final ResourceLocation PIECES = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID, "piece");
    /** The shader drawing the lightmap the first-person hand is drawn by ({@link HandLight}). */
    public static final ResourceLocation HAND = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID, "hand_light");
    /** The shader drawing mods' textured quads, which reads no block. */
    public static final ResourceLocation QUADS = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID, "lit_quads");
    /** The blocks the light shader reads, and those that light points (particles, the hand): all but the quad's. */
    private static final Set<Block> LIGHT_SHADER_BLOCKS = EnumSet.copyOf(Block.LIGHT_SHADER);
    public static final Set<Block> LIT_POINT_BLOCKS = EnumSet.of(Block.FRAME, Block.LIGHTS, Block.SHADOWS,
        Block.SHIP_SHADOWS);
    /** The blocks a beam in the air is drawn from, ships' shadows among them. */
    static final Set<Block> HAZE_BLOCKS = EnumSet.of(Block.FRAME, Block.LIGHTS, Block.SHADOWS, Block.SHIP_SHADOWS,
        Block.HAZE);
    /** The kinds of uniform Veil passes over in a block when they come as an array. */
    private static final Set<Integer> KINDS_VEIL_KNOWS = Set.of(GL11.GL_INT, GL20.GL_INT_VEC2, GL20.GL_INT_VEC3,
        GL20.GL_INT_VEC4, GL11.GL_FLOAT, GL20.GL_FLOAT_VEC2, GL20.GL_FLOAT_VEC3, GL20.GL_FLOAT_VEC4, GL20.GL_FLOAT_MAT2,
        GL20.GL_FLOAT_MAT3, GL20.GL_FLOAT_MAT4);

    /** The first pass's shaders as last loaded and checked, by {@link #firstPassIndex}; null where not. */
    private static final ShaderInstance[] FIRST_PASS_LOADED = new ShaderInstance[FIRST_PASS.size()];
    /** The second pass's shaders at half the resolution as last loaded and checked, as listed; null where not. */
    private static final ShaderInstance[] TRANSLUCENT_HALF_LOADED = new ShaderInstance[TRANSLUCENT_HALF.size()];
    /** Each other shader as last loaded, or null until it has loaded and passed the check. */
    private static ShaderInstance composite;
    private static ShaderInstance ownSkipComposite;
    private static ShaderInstance translucent;
    private static ShaderInstance partialTranslucent;
    private static ShaderInstance wrappingTranslucent;
    private static ShaderInstance particles;
    private static ShaderInstance pieces;
    private static ShaderInstance hand;
    private static ShaderInstance quads;
    /** Each shader's blocks' indices in the program it draws with, asked again only as it names another. */
    private static final KeptPerProgram<int[]> BLOCK_INDICES = new KeptPerProgram<>();
    /** How many uniform buffer binding points the device has, found as the first shader loads; -1 until then. */
    private static int bindingPoints = -1;

    private LightShaders() {
    }

    /** A block's binding point: one of the topmost, clear of other mods' blocks, handed out from the bottom. */
    public static int binding(Block block) {
        return bindingPoints - Block.values().length + block.ordinal();
    }

    /**
     * A shader as it loads: its name, its vertex format, what takes it once loaded, and whether it loads among the
     * game's core shaders, which Veil compiles again with its buffers' outputs, as particles draw into its buffers.
     */
    public record Program(ResourceLocation name, VertexFormat format, Consumer<ShaderInstance> loaded, boolean core) {
    }

    /** Every shader of Luminel's, as it loads. */
    public static List<Program> programs() {
        return programs(false);
    }

    /** A stock sky or stand-in fill writes the same finished color as the whole pass, with a different depth test. */
    static List<Program> programs(boolean shareFills) {
        List<Program> programs = new ArrayList<>();
        for (DepthGpu.Shading shading : DepthGpu.Shading.values()) {
            for (DepthGpu.VolumeRead reads : DepthGpu.VolumeRead.values()) {
                addFirstPass(programs, shading, reads, shareFills && shading.writesColor());
            }
        }
        programs.add(new Program(COMPOSITE, FORMAT, shader -> composite = checkedComposite(shader), false));
        programs.add(new Program(OWN_SKIP_COMPOSITE, FORMAT, shader -> ownSkipComposite = checkedComposite(shader),
            false));
        programs.add(new Program(TRANSLUCENT, FORMAT, LightShaders::translucentLoaded, false));
        programs.add(new Program(PARTIAL_TRANSLUCENT, FORMAT, LightShaders::partialTranslucentLoaded, false));
        programs.add(new Program(WRAPPING_TRANSLUCENT, FORMAT, LightShaders::wrappingTranslucentLoaded, false));
        for (ResourceLocation name : TRANSLUCENT_HALF) {
            programs.add(new Program(name, FORMAT, shader -> translucentHalfLoaded(name, shader), false));
        }
        programs.add(new Program(PARTICLES, DefaultVertexFormat.PARTICLE, LightShaders::particlesLoaded, true));
        programs.add(new Program(PIECES, DefaultVertexFormat.PARTICLE, LightShaders::piecesLoaded, true));
        programs.add(new Program(HAND, FORMAT, LightShaders::handLoaded, false));
        programs.add(new Program(QUADS, DefaultVertexFormat.POSITION_TEX_COLOR, shader -> quads = shader, false));
        return programs;
    }

    /**
     * Lets go of the shaders the loader loaded, as they are closed for the next load; not of the core ones, which the
     * game has loaded anew by then.
     */
    static void forget() {
        Arrays.fill(FIRST_PASS_LOADED, null);
        Arrays.fill(TRANSLUCENT_HALF_LOADED, null);
        composite = null;
        ownSkipComposite = null;
        translucent = null;
        partialTranslucent = null;
        wrappingTranslucent = null;
        hand = null;
        quads = null;
    }

    private static void addFirstPass(List<Program> programs, DepthGpu.Shading shading, DepthGpu.VolumeRead reads,
        boolean share) {
        programs.add(firstPassProgram(firstPassIndex(shading, reads, 0), share));
        programs.add(firstPassProgram(firstPassIndex(shading, reads, KEEP_FORM), false));
        if (!share) {
            programs.add(firstPassProgram(firstPassIndex(shading, reads, FILL_FORM), false));
        }
    }

    /** Reuse the checked whole shader for the exact volume read mode, even when that check failed. */
    private static Program firstPassProgram(int index, boolean share) {
        return new Program(FIRST_PASS.get(index), FORMAT, shader -> firstPassLoaded(index, shader, share), false);
    }

    private static void firstPassLoaded(int index, ShaderInstance shader, boolean share) {
        boolean whole = index % FORMS.size() == 0;
        boolean readsPlainly = index / FORMS.size() % READS.size() == 0;
        if (whole && !readsPlainly) {
            FIRST_PASS_LOADED[index] = checkedPartial(shader);
        } else {
            FIRST_PASS_LOADED[index] = checked(shader, LIGHT_SHADER_BLOCKS) ? shader : null;
        }
        if (share) {
            FIRST_PASS_LOADED[index + FILL_FORM] = FIRST_PASS_LOADED[index];
        }
    }

    /** A composite's shader as loaded if it passes the check for the blocks it reads, else null. */
    private static ShaderInstance checkedComposite(ShaderInstance shader) {
        return checked(shader, COMPOSITE_BLOCKS) ? shader : null;
    }

    /** Takes a shader of the second pass at half the resolution as loaded under that name if fit. */
    private static void translucentHalfLoaded(ResourceLocation name, ShaderInstance shader) {
        TRANSLUCENT_HALF_LOADED[TRANSLUCENT_HALF.indexOf(name)] = checked(shader, LIGHT_SHADER_BLOCKS) ? shader
            : null;
    }

    /** Takes the translucent pass's shader as loaded, checked as the first pass's are. */
    private static void translucentLoaded(ShaderInstance shader) {
        translucent = checked(shader, LIGHT_SHADER_BLOCKS) ? shader : null;
    }

    /** Takes the translucent pass's shader reading partial volumes as loaded, checked likewise. */
    private static void partialTranslucentLoaded(ShaderInstance shader) {
        partialTranslucent = checkedPartial(shader);
    }

    /** Takes the translucent pass's shader reading side shares as loaded, checked likewise. */
    private static void wrappingTranslucentLoaded(ShaderInstance shader) {
        wrappingTranslucent = checkedPartial(shader);
    }

    /**
     * A shader reading partial volumes if it passes the check, or null, logged: frames drawing such a volume then take
     * the plain shader, which reads blocks filled in part from any place round them.
     */
    private static ShaderInstance checkedPartial(ShaderInstance shader) {
        if (checked(shader, LIGHT_SHADER_BLOCKS)) {
            return shader;
        }
        Luminel.LOGGER.error("The light shader {} reading blocks filled in part failed its check; the plain one is"
            + " drawn in its place, reading them from any place round them", shader.getName());
        return null;
    }

    /** The names of the first pass's shaders, by {@link #firstPassIndex}. */
    private static List<ResourceLocation> firstPassShaders() {
        List<ResourceLocation> names = new ArrayList<>();
        for (DepthGpu.Shading shading : DepthGpu.Shading.values()) {
            for (String reads : READS) {
                FORMS.forEach(form -> names.add(ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID,
                    "depth_lights" + shading.program + reads + form)));
            }
        }
        return List.copyOf(names);
    }

    /** Where a shader of the first pass stands in {@link #FIRST_PASS}: form 0 whole, 1 half and 2 fill. */
    private static int firstPassIndex(DepthGpu.Shading shading, DepthGpu.VolumeRead reads, int form) {
        return (shading.ordinal() * READS.size() + reads.ordinal()) * FORMS.size() + form;
    }

    /**
     * The shader drawing a frame's first pass whole by its shader, reading the volumes as asked where that one has
     * loaded, else the next plainer; null while the plain one has not.
     */
    public static ShaderInstance firstPass(DepthGpu.Shading shading, DepthGpu.VolumeRead reads) {
        return picked(reads, FIRST_PASS_LOADED[firstPassIndex(shading, DepthGpu.VolumeRead.PLAIN, 0)],
            FIRST_PASS_LOADED[firstPassIndex(shading, DepthGpu.VolumeRead.PARTIAL, 0)],
            FIRST_PASS_LOADED[firstPassIndex(shading, DepthGpu.VolumeRead.WRAPPING, 0)]);
    }

    /**
     * The shader of a step of a frame's first pass at half the resolution, by its shader, reading the volumes as asked;
     * a composite the same for every frame; null while it has not loaded.
     */
    public static ShaderInstance half(DepthGpu.Shading shading, DepthGpu.VolumeRead reads, DepthGpu.HalfStep step) {
        return switch (step) {
            case KEEP -> FIRST_PASS_LOADED[firstPassIndex(shading, reads, KEEP_FORM)];
            case COMPOSITE -> composite;
            case OWN_SKIP_COMPOSITE -> ownSkipComposite;
            case FILL -> FIRST_PASS_LOADED[firstPassIndex(shading, reads, FILL_FORM)];
        };
    }

    /** Takes the particle shader as loaded, checked for the blocks it reads. */
    private static void particlesLoaded(ShaderInstance shader) {
        particles = checked(shader, LIT_POINT_BLOCKS) ? shader : null;
    }

    /** Takes the pieces' shader as loaded, checked likewise. */
    private static void piecesLoaded(ShaderInstance shader) {
        pieces = checked(shader, LIT_POINT_BLOCKS) ? shader : null;
    }

    /** Takes the hand's shader as loaded, checked for the blocks it reads; it has no projection. */
    private static void handLoaded(ShaderInstance shader) {
        hand = fits(shader, LIT_POINT_BLOCKS) ? shader : null;
    }

    /** The hand's shader, or null while it has not loaded. */
    public static ShaderInstance hand() {
        return hand;
    }

    /** The particle shader, or null while it has not loaded. */
    public static ShaderInstance particles() {
        return particles;
    }

    /** The shader of pieces of blocks and items, or null while it has not loaded. */
    public static ShaderInstance pieces() {
        return pieces;
    }

    /** The shader of mods' textured quads, or null while it has not loaded. */
    public static ShaderInstance quads() {
        return quads;
    }

    /**
     * The translucent pass's shader, reading the volumes as asked where that one has loaded, else the next plainer, or
     * null while the plain one has not.
     */
    public static ShaderInstance translucent(DepthGpu.VolumeRead reads) {
        return picked(reads, translucent, partialTranslucent, wrappingTranslucent);
    }

    /** The second pass's shader keeping pixels at half the resolution, reading the volumes as asked, or null. */
    public static ShaderInstance translucentKept(DepthGpu.VolumeRead reads) {
        return TRANSLUCENT_HALF_LOADED[TRANSLUCENT_HALF.indexOf(TRANSLUCENT_KEPT.get(reads.ordinal()))];
    }

    /** The second pass's shader putting those together, reading the volumes as asked, or null while not loaded. */
    public static ShaderInstance translucentComposite(DepthGpu.VolumeRead reads) {
        return TRANSLUCENT_HALF_LOADED[TRANSLUCENT_HALF.indexOf(TRANSLUCENT_COMPOSITES.get(reads.ordinal()))];
    }

    /** The second pass's shaders of a form, by how they read the volumes. */
    private static List<ResourceLocation> translucentShaders(String form) {
        return READS.stream().map(reads -> ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID,
            "depth_lights_translucent" + reads + form)).toList();
    }

    /**
     * The shaders drawing lights through their masks in that form, made from those reading side shares without masks
     * ({@link MaskedSources}), in the order drawn: the first pass's whole, or keeping pixels and filling in, where one
     * writing the finished color fills in by the whole one; or the second pass's whole, or keeping pixels and putting
     * them together.
     */
    static List<LateShaders.Late> masked(DepthGpu.Masked form) {
        if (form.shading() == null) {
            int reads = DepthGpu.VolumeRead.WRAPPING.ordinal();
            return form.half() ? List.of(masked(TRANSLUCENT_KEPT.get(reads)),
                masked(TRANSLUCENT_COMPOSITES.get(reads))) : List.of(masked(WRAPPING_TRANSLUCENT));
        }
        LateShaders.Late whole = masked(form.shading(), 0);
        return !form.half() ? List.of(whole) : List.of(masked(form.shading(), KEEP_FORM),
            form.shading().writesColor() ? whole : masked(form.shading(), FILL_FORM));
    }

    private static LateShaders.Late masked(DepthGpu.Shading shading, int form) {
        return masked(FIRST_PASS.get(firstPassIndex(shading, DepthGpu.VolumeRead.WRAPPING, form)));
    }

    private static LateShaders.Late masked(ResourceLocation shader) {
        return new LateShaders.Late(MaskedSources.twin(shader), LIGHT_SHADER_BLOCKS);
    }

    /** Of one shader's three, the one reading the volumes as asked if it has loaded, else the next plainer. */
    private static ShaderInstance picked(DepthGpu.VolumeRead reads, ShaderInstance plain, ShaderInstance partial,
        ShaderInstance wrapping) {
        if (reads == DepthGpu.VolumeRead.WRAPPING && wrapping != null) {
            return wrapping;
        }
        return reads != DepthGpu.VolumeRead.PLAIN && partial != null ? partial : plain;
    }

    /** Whether a shader as loaded can be drawn with: those blocks fit what is written and it has the projection. */
    static boolean checked(ShaderInstance shader, Set<Block> blocks) {
        if (shader.PROJECTION_MATRIX == null) {
            Luminel.LOGGER.error("The light shader has no projection uniform ProjMat; the lights are not drawn");
            return false;
        }
        return fits(shader, blocks);
    }

    /** Whether those blocks of a shader as loaded fit what is written; what Veil would warn of is only logged. */
    private static boolean fits(ShaderInstance shader, Set<Block> blocks) {
        if (bindingPoints < 0) {
            bindingPoints = GL11.glGetInteger(GL31.GL_MAX_UNIFORM_BUFFER_BINDINGS);
        }
        int program = shader.getId();
        for (Block block : blocks) {
            if (!fits(program, block)) {
                return false;
            }
        }
        logWhatVeilWarnsOf(shader);
        return true;
    }

    /**
     * Binds the light shader's blocks to the renderer's binding points before it draws, a composite's two alone;
     * false if one is missing.
     */
    public static boolean bindBlocks(ShaderInstance shader) {
        boolean composites = shader == composite || shader == ownSkipComposite;
        return bindBlocks(shader, composites ? COMPOSITE_BLOCKS : LIGHT_SHADER_BLOCKS);
    }

    /** Binds those blocks of a shader to the renderer's binding points before it draws; false if one is missing. */
    public static boolean bindBlocks(ShaderInstance shader, Set<Block> blocks) {
        int program = shader.getId();
        int[] indices = BLOCK_INDICES.get(shader, program, LightShaders::blockIndices);
        for (Block block : blocks) {
            int index = indices[block.ordinal()];
            if (index == GL31.GL_INVALID_INDEX) {
                return false;
            }
            GL31.glUniformBlockBinding(program, index, binding(block));
        }
        return true;
    }

    /** Every block's index in a program, by the block's ordinal, {@code GL_INVALID_INDEX} for one it lacks. */
    private static int[] blockIndices(int program) {
        int[] indices = new int[Block.values().length];
        for (Block block : Block.values()) {
            indices[block.ordinal()] = GL31.glGetUniformBlockIndex(program, block.shaderName());
        }
        return indices;
    }

    /**
     * Logs every block member Veil warns of as a shader loads: anything but an array of two or more of a kind it knows,
     * so a lone value or an array of structs, which is why the 1.21.1 blocks hold rows of ints or floats alone.
     */
    private static void logWhatVeilWarnsOf(ShaderInstance shader) {
        int program = shader.getId();
        int uniforms = GL20.glGetProgrami(program, GL20.GL_ACTIVE_UNIFORMS);
        for (int uniform = 0; uniform < uniforms; uniform++) {
            if (GL31.glGetActiveUniformsi(program, uniform, GL31.GL_UNIFORM_BLOCK_INDEX) == GL31.GL_INVALID_INDEX
                || passedOverByVeil(program, uniform)) {
                continue;
            }
            Luminel.LOGGER.error("The light shader {} has {} in a uniform block, which is not an array of ints, floats,"
                + " their vectors or float matrices; Veil warns of it as the shader loads",
                shader.getName(), GL31.glGetActiveUniformName(program, uniform));
        }
    }

    /** Whether a uniform in a block is an array of two or more of a kind Veil knows, which Veil says nothing of. */
    private static boolean passedOverByVeil(int program, int uniform) {
        return GL31.glGetActiveUniformsi(program, uniform, GL31.GL_UNIFORM_SIZE) > 1
            && KINDS_VEIL_KNOWS.contains(GL31.glGetActiveUniformsi(program, uniform, GL31.GL_UNIFORM_TYPE));
    }

    /** Whether a program has that uniform block and it fits in what is written, saying why not when it does not. */
    private static boolean fits(int program, Block block) {
        int index = GL31.glGetUniformBlockIndex(program, block.shaderName());
        if (index == GL31.GL_INVALID_INDEX) {
            Luminel.LOGGER.error("The light shader has no uniform block {}; the lights are not drawn",
                block.shaderName());
            return false;
        }
        int size = GL31.glGetActiveUniformBlocki(program, index, GL31.GL_UNIFORM_BLOCK_DATA_SIZE);
        if (size > block.bytes()) {
            Luminel.LOGGER.error("The light shader's uniform block {} holds {} bytes where only {} are written; the"
                + " lights are not drawn", block.shaderName(), size, block.bytes());
            return false;
        }
        return true;
    }
}

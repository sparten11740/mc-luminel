package dev.luminel.render;

import com.mojang.blaze3d.vertex.VertexFormat;
import dev.luminel.Luminel;
import dev.luminel.render.ShaderContract.Block;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL31;

/**
 * Luminel's core shaders on 1.21.1, all reading the lights' uniform blocks: each loader's wiring registers them as the
 * game loads its shaders, and each is used only if the blocks it reads fit what {@link LightBlocks} writes and it has
 * the projection uniform {@code ProjMat}, which the hand's lightmap draws without. The game gives them no defines, so
 * each variant of the light shader defines its own.
 *
 * <p>The blocks are bound each time the renderer draws ({@link #bindBlocks}), not once: linking a program again sets
 * every block back to binding 0, and Veil compiles every core shader again after loading and as its buffers go on or
 * off, into a program of its own. The blocks' indices are asked of each program once, as the driver's answer makes
 * the CPU wait for it. Veil then warns of every block member that is not an array of a kind it knows, which
 * {@link #logWhatVeilWarnsOf} logs for the play tests to fail on.
 */
public final class LightShaders {
    /** No vertex format: the vertex shader places the quad's corners from their vertex numbers alone. */
    public static final VertexFormat FORMAT = VertexFormat.builder().build();
    /** The shader drawing the lights, screened into the main colour. */
    public static final ResourceLocation LIGHTS = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID,
        "depth_lights");
    /** The shader for a frame with a light standing in for its block's game light, drawn unblended. */
    public static final ResourceLocation STAND_IN = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID,
        "depth_lights_stand_in");
    /** The shader of the second pass, screened into the translucent geometry drawn since the first. */
    public static final ResourceLocation TRANSLUCENT = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID,
        "depth_lights_translucent");
    /** The three above reading partial volumes, for a frame drawing one ({@link ShaderContract}). */
    public static final ResourceLocation PARTIAL_LIGHTS = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID,
        "depth_lights_partial");
    public static final ResourceLocation PARTIAL_STAND_IN = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID,
        "depth_lights_stand_in_partial");
    public static final ResourceLocation PARTIAL_TRANSLUCENT = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID,
        "depth_lights_translucent_partial");
    /** The three above reading side shares too, for a frame drawing a volume whose cells keep them. */
    public static final ResourceLocation WRAPPING_LIGHTS = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID,
        "depth_lights_wrapping");
    public static final ResourceLocation WRAPPING_STAND_IN = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID,
        "depth_lights_stand_in_wrapping");
    public static final ResourceLocation WRAPPING_TRANSLUCENT = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID,
        "depth_lights_translucent_wrapping");
    /**
     * The lights' and the stand-in shader for half the resolution, each reading the volumes plainly, partially and
     * wrapping: the pass keeping every other pixel ({@code _half}) and the pass putting them together
     * ({@code _composite}), indexed as {@link #halfIndex} says.
     */
    public static final List<ResourceLocation> HALF = halfShaders();
    /** The game's particle shader with the lights added to each particle's light. */
    public static final ResourceLocation PARTICLES = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID, "particle");
    /** The shader drawing the lightmap the first-person hand is drawn by ({@link HandLight}). */
    public static final ResourceLocation HAND = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID, "hand_light");
    /** The blocks the shaders lighting points read, the particles' and the hand's: every block but the quad's. */
    public static final Set<Block> LIT_POINT_BLOCKS = EnumSet.complementOf(EnumSet.of(Block.QUAD));
    /** The kinds of uniform Veil passes over in a block when they come as an array. */
    private static final Set<Integer> KINDS_VEIL_KNOWS = Set.of(GL11.GL_INT, GL20.GL_INT_VEC2, GL20.GL_INT_VEC3,
        GL20.GL_INT_VEC4, GL11.GL_FLOAT, GL20.GL_FLOAT_VEC2, GL20.GL_FLOAT_VEC3, GL20.GL_FLOAT_VEC4, GL20.GL_FLOAT_MAT2,
        GL20.GL_FLOAT_MAT3, GL20.GL_FLOAT_MAT4);

    /** Each shader as last loaded, or null until it has loaded and passed the check. */
    private static ShaderInstance lights;
    private static ShaderInstance standIn;
    private static ShaderInstance translucent;
    private static ShaderInstance partialLights;
    private static ShaderInstance partialStandIn;
    private static ShaderInstance partialTranslucent;
    private static ShaderInstance wrappingLights;
    private static ShaderInstance wrappingStandIn;
    private static ShaderInstance wrappingTranslucent;
    private static ShaderInstance particles;
    /** The shaders for half the resolution as last loaded and checked, by {@link #halfIndex}; null where not. */
    private static final ShaderInstance[] HALF_LOADED = new ShaderInstance[HALF.size()];
    private static ShaderInstance hand;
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

    /** Takes the lights' shader as loaded, if it passes the check; what Veil would warn of is only logged. */
    public static void lightsLoaded(ShaderInstance shader) {
        lights = checked(shader, EnumSet.allOf(Block.class)) ? shader : null;
    }

    /** Takes the stand-in shader as the game has loaded it, checked as the lights' is. */
    public static void standInLoaded(ShaderInstance shader) {
        standIn = checked(shader, EnumSet.allOf(Block.class)) ? shader : null;
    }

    /** Takes the translucent pass's shader as the game has loaded it, checked as the lights' is. */
    public static void translucentLoaded(ShaderInstance shader) {
        translucent = checked(shader, EnumSet.allOf(Block.class)) ? shader : null;
    }

    /** Takes the lights' shader reading partial volumes as the game has loaded it, checked as the lights' is. */
    public static void partialLightsLoaded(ShaderInstance shader) {
        partialLights = checkedPartial(shader);
    }

    /** Takes the stand-in shader reading partial volumes as the game has loaded it, checked as the lights' is. */
    public static void partialStandInLoaded(ShaderInstance shader) {
        partialStandIn = checkedPartial(shader);
    }

    /** Takes the translucent pass's shader reading partial volumes as the game has loaded it, checked likewise. */
    public static void partialTranslucentLoaded(ShaderInstance shader) {
        partialTranslucent = checkedPartial(shader);
    }

    /** Takes the lights' shader reading side shares as the game has loaded it, checked as the lights' is. */
    public static void wrappingLightsLoaded(ShaderInstance shader) {
        wrappingLights = checkedPartial(shader);
    }

    /** Takes the stand-in shader reading side shares as the game has loaded it, checked as the lights' is. */
    public static void wrappingStandInLoaded(ShaderInstance shader) {
        wrappingStandIn = checkedPartial(shader);
    }

    /** Takes the translucent pass's shader reading side shares as the game has loaded it, checked likewise. */
    public static void wrappingTranslucentLoaded(ShaderInstance shader) {
        wrappingTranslucent = checkedPartial(shader);
    }

    /**
     * A shader reading partial volumes if it passes the check, or null, logged: frames drawing such a volume then take
     * the plain shader, which reads blocks filled in part from any place round them.
     */
    private static ShaderInstance checkedPartial(ShaderInstance shader) {
        if (checked(shader, EnumSet.allOf(Block.class))) {
            return shader;
        }
        Luminel.LOGGER.error("The light shader {} reading blocks filled in part failed its check; the plain one is"
            + " drawn in its place, reading them from any place round them", shader.getName());
        return null;
    }

    /** The names of the shaders for half the resolution, by {@link #halfIndex}. */
    private static List<ResourceLocation> halfShaders() {
        List<ResourceLocation> names = new ArrayList<>();
        for (String light : List.of("depth_lights", "depth_lights_stand_in")) {
            for (String reads : List.of("", "_partial", "_wrapping")) {
                names.add(ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID, light + reads + "_half"));
                names.add(ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID, light + reads + "_composite"));
            }
        }
        return List.copyOf(names);
    }

    /** Where a shader for half the resolution stands in {@link #HALF}. */
    private static int halfIndex(boolean standIn, DepthGpu.VolumeRead reads, boolean composite) {
        return (standIn ? 2 * DepthGpu.VolumeRead.values().length : 0) + 2 * reads.ordinal() + (composite ? 1 : 0);
    }

    /** Takes a shader for half the resolution as the game has loaded it under that name, checked as the lights' is. */
    public static void halfLoaded(ResourceLocation name, ShaderInstance shader) {
        HALF_LOADED[HALF.indexOf(name)] = checked(shader, EnumSet.allOf(Block.class)) ? shader : null;
    }

    /**
     * The shader for half the resolution, the pass keeping every other pixel or that putting them together, for a frame
     * with or without a light standing in, reading the volumes as asked; null while it has not loaded.
     */
    public static ShaderInstance half(boolean standIn, DepthGpu.VolumeRead reads, boolean composite) {
        return HALF_LOADED[halfIndex(standIn, reads, composite)];
    }

    /** Takes the particle shader as the game has loaded it, checked for the blocks it reads. */
    public static void particlesLoaded(ShaderInstance shader) {
        particles = checked(shader, LIT_POINT_BLOCKS) ? shader : null;
    }

    /** Takes the hand's shader as the game has loaded it, checked for the blocks it reads; it has no projection. */
    public static void handLoaded(ShaderInstance shader) {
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

    /**
     * The translucent pass's shader, reading the volumes as asked where that one has loaded, else the next plainer, or
     * null while the plain one has not.
     */
    public static ShaderInstance translucent(DepthGpu.VolumeRead reads) {
        return picked(reads, translucent, partialTranslucent, wrappingTranslucent);
    }

    /** The stand-in shader, reading the volumes as asked where that one has loaded, else the next plainer. */
    public static ShaderInstance standIn(DepthGpu.VolumeRead reads) {
        return picked(reads, standIn, partialStandIn, wrappingStandIn);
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
    private static boolean checked(ShaderInstance shader, Set<Block> blocks) {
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

    /** Binds the light shader's blocks to the renderer's binding points before it draws; false if one is missing. */
    public static boolean bindBlocks(ShaderInstance shader) {
        return bindBlocks(shader, EnumSet.allOf(Block.class));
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

    /** The lights' shader, reading the volumes as asked where that one has loaded, else the next plainer. */
    public static ShaderInstance lights(DepthGpu.VolumeRead reads) {
        return picked(reads, lights, partialLights, wrappingLights);
    }

    /**
     * Logs every block member Veil would warn of at each link: anything but an array of two or more of a kind it knows,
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
                + " their vectors or float matrices; Veil warns of it each time it links the shader",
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

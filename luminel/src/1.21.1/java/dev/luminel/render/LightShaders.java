package dev.luminel.render;

import com.mojang.blaze3d.vertex.VertexFormat;
import dev.luminel.Luminel;
import dev.luminel.render.ShaderContract.Block;
import java.util.Set;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL31;

/**
 * The depth renderer's two core shaders on 1.21.1, {@code assets/luminel/shaders/core/depth_lights.json} and {@code
 * depth_lights_stand_in.json}, each the one vertex shader placing the lights' quad with a fragment shader importing
 * the light shader ({@code luminel:depth_lights.glsl}), the second defining {@code STAND_IN} first, since 1.21.1's
 * shaders take no defines from the game. Each loader's wiring registers them as the game loads its shaders,
 * so a broken shader fails loudly as the game starts, and hands each back here once loaded. Each shader's uniform
 * blocks are checked as it loads to fit in what {@link LightBlocks} writes, and the game's projection uniform
 * ({@code ProjMat}) for being there: a shader that disagrees is not used. The blocks are bound to the binding points
 * the renderer fills each time it draws ({@link #bindBlocks}), not once as it loads: linking a program again sets
 * every block back to binding 0, and Veil links every core shader of the game's again once it has loaded them, and
 * again each time its buffers go on or off. Each time it does it looks up every uniform the program has, a block's
 * among them, and warns of every one that is not an array of a kind it knows, so a shader's blocks are checked for
 * holding nothing else too ({@link #logWhatVeilWarnsOf}), which is logged for the play tests to fail on.
 */
public final class LightShaders {
    /**
     * The vertex format the shaders are registered with: none, as the vertex shader places the quad's corners from
     * their vertex numbers alone.
     */
    public static final VertexFormat FORMAT = VertexFormat.builder().build();
    /** The shader drawing the lights, screened into the main colour. */
    public static final ResourceLocation LIGHTS = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID,
        "depth_lights");
    /**
     * The shader for a frame with a light standing in for its block's game light, which defines {@code STAND_IN} for
     * the shader's body and is drawn unblended.
     */
    public static final ResourceLocation STAND_IN = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID,
        "depth_lights_stand_in");
    /**
     * The kinds of uniform Veil knows, which it passes over in a block when they come as an array: ints, floats, their
     * vectors and the square float matrices.
     */
    private static final Set<Integer> KINDS_VEIL_KNOWS = Set.of(GL11.GL_INT, GL20.GL_INT_VEC2, GL20.GL_INT_VEC3,
        GL20.GL_INT_VEC4, GL11.GL_FLOAT, GL20.GL_FLOAT_VEC2, GL20.GL_FLOAT_VEC3, GL20.GL_FLOAT_VEC4, GL20.GL_FLOAT_MAT2,
        GL20.GL_FLOAT_MAT3, GL20.GL_FLOAT_MAT4);

    /** Each shader as last loaded, or null until it has loaded and passed the check. */
    private static ShaderInstance lights;
    private static ShaderInstance standIn;
    /** How many uniform buffer binding points the device has, found as the first shader loads; -1 until then. */
    private static int bindingPoints = -1;

    private LightShaders() {
    }

    /**
     * The binding point the renderer binds a block's buffer to: one of the topmost, out of the way of other mods'
     * blocks, which are handed out from the bottom.
     */
    public static int binding(Block block) {
        return bindingPoints - Block.values().length + block.ordinal();
    }

    /**
     * Takes the lights' shader as the game has loaded it, unless one of its uniform blocks needs more than the renderer
     * writes or it has no projection uniform, which is logged. A block Veil would warn of is logged too, but drawn
     * with: it costs only lines in the log.
     */
    public static void lightsLoaded(ShaderInstance shader) {
        lights = checked(shader) ? shader : null;
    }

    /** Takes the stand-in shader as the game has loaded it, checked as the lights' is. */
    public static void standInLoaded(ShaderInstance shader) {
        standIn = checked(shader) ? shader : null;
    }

    /** The stand-in shader, or null while it has not loaded. */
    public static ShaderInstance standIn() {
        return standIn;
    }

    /** Whether a shader as loaded can be drawn with: its blocks fit what is written and it has the projection. */
    private static boolean checked(ShaderInstance shader) {
        if (bindingPoints < 0) {
            bindingPoints = GL11.glGetInteger(GL31.GL_MAX_UNIFORM_BUFFER_BINDINGS);
        }
        if (shader.PROJECTION_MATRIX == null) {
            Luminel.LOGGER.error("The light shader has no projection uniform ProjMat; the lights are not drawn");
            return false;
        }
        int program = shader.getId();
        for (Block block : Block.values()) {
            if (!fits(program, block)) {
                return false;
            }
        }
        logWhatVeilWarnsOf(shader);
        return true;
    }

    /**
     * Binds the shader's uniform blocks to the binding points the renderer fills, as it is about to draw, and answers
     * whether all are there: the program may have been linked again since it loaded.
     */
    public static boolean bindBlocks(ShaderInstance shader) {
        int program = shader.getId();
        for (Block block : Block.values()) {
            int index = GL31.glGetUniformBlockIndex(program, block.shaderName());
            if (index == GL31.GL_INVALID_INDEX) {
                return false;
            }
            GL31.glUniformBlockBinding(program, index, binding(block));
        }
        return true;
    }

    /** The lights' shader, or null while it has not loaded. */
    public static ShaderInstance lights() {
        return lights;
    }

    /**
     * Logs every uniform in a block of the shader's, whichever block, that Veil would warn of each time it links the
     * shader again: one that is not an array of two or more of a kind Veil knows. A lone value is one, and so is every
     * member of every entry of an array of structs, which is why the 1.21.1 shaders' blocks hold rows of ints or floats
     * alone. The play tests fail on the line ({@code quiet}).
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

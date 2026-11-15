package dev.luminel.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.luminel.Luminel;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL31;

/**
 * The depth renderer's core shaders on 1.21.1, one for each shaping mode: {@code
 * assets/luminel/shaders/core/depth_lights_<mode>.json}, each a fragment shader defining its mode and importing the
 * light shader ({@code luminel:depth_lights.glsl}), since 1.21.1's shaders take no defines from the game. Each loader's
 * wiring registers them as the game loads its shaders, so a broken shader fails loudly as the game starts, and hands
 * each back here once loaded. Each shader's two uniform blocks are checked as it loads to fit in what {@link
 * LightBlocks} writes, and the game's projection uniform ({@code ProjMat}) for being there: a shader that disagrees is
 * not used. The blocks are bound to the binding points the renderer fills each time it draws ({@link #bindBlocks}),
 * not once as it loads: linking a program again sets every block back to binding 0, and Veil links every core shader
 * of the game's again once it has loaded them, and again each time its buffers go on or off.
 */
public final class LightShaders {
    /** The vertex format the shaders are drawn with: the corners of a screen-filling quad, as the game's blit is. */
    public static final VertexFormat FORMAT = DefaultVertexFormat.BLIT_SCREEN;
    /** The main target's depth, read as a texture. */
    public static final String DEPTH_SAMPLER = "DepthSampler";
    /** A copy of the main target's colour, read by the modes that shape light by what is on screen. */
    public static final String SCENE_SAMPLER = "SceneSampler";
    /** The additive mode's switch for the surface term: 1 while light takes on some of a strongly coloured surface's
     * colour, read from the scene's copy, 0 while it keeps its own. */
    public static final String SURFACE_COLOUR = "SurfaceColour";
    /** The uniform blocks as the shader names them: the frame's, and the lights'. */
    private static final String FRAME_BLOCK = "LuminelFrame";
    private static final String LIGHTS_BLOCK = "LuminelLights";

    /** Each mode's shader as last loaded; a mode is missing until its shader has loaded and passed the check. */
    private static final Map<Shaping, ShaderInstance> LOADED = new EnumMap<>(Shaping.class);
    /** The binding points the two blocks are bound to: the topmost two, out of the way of other mods' blocks, which
     * are handed out from the bottom. Found as the first shader loads, -1 until then. */
    private static int frameBinding = -1;
    private static int lightsBinding = -1;

    private LightShaders() {
    }

    /** Each mode's shader by its location, for the loaders' wiring to register. */
    public static Map<Shaping, ResourceLocation> locations() {
        Map<Shaping, ResourceLocation> locations = new EnumMap<>(Shaping.class);
        for (Shaping shaping : Shaping.values()) {
            locations.put(shaping, ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID,
                "depth_lights_" + shaping.name().toLowerCase()));
        }
        return Collections.unmodifiableMap(locations);
    }

    /**
     * Takes a mode's shader as the game has loaded it, binding its uniform blocks to the renderer's binding points,
     * unless its blocks need more than the renderer writes or it has no projection uniform, which is logged.
     */
    public static void loaded(Shaping shaping, ShaderInstance shader) {
        LOADED.remove(shaping);
        if (frameBinding < 0) {
            int bindings = GL11.glGetInteger(GL31.GL_MAX_UNIFORM_BUFFER_BINDINGS);
            frameBinding = bindings - 2;
            lightsBinding = bindings - 1;
        }
        if (shader.PROJECTION_MATRIX == null) {
            Luminel.LOGGER.error("The light shader has no projection uniform ProjMat; the lights are not drawn");
            return;
        }
        int program = shader.getId();
        if (fits(program, FRAME_BLOCK, LightBlocks.FRAME_BYTES)
            && fits(program, LIGHTS_BLOCK, LightBlocks.LIGHTS_BYTES)) {
            LOADED.put(shaping, shader);
        }
    }

    /**
     * Binds the shader's two uniform blocks to the binding points the renderer fills, as it is about to draw, and
     * answers whether both are there: the program may have been linked again since it loaded.
     */
    public static boolean bindBlocks(ShaderInstance shader) {
        int program = shader.getId();
        return bindBlock(program, FRAME_BLOCK, frameBinding) && bindBlock(program, LIGHTS_BLOCK, lightsBinding);
    }

    /** That mode's shader, or null while it has not loaded. */
    public static ShaderInstance of(Shaping shaping) {
        return LOADED.get(shaping);
    }

    /** The binding point the renderer binds the frame's block to. */
    public static int frameBinding() {
        return frameBinding;
    }

    /** The binding point the renderer binds the lights' block to. */
    public static int lightsBinding() {
        return lightsBinding;
    }

    /** Whether a program has that uniform block and it fits in what is written, saying why not when it does not. */
    private static boolean fits(int program, String block, int bytes) {
        int index = GL31.glGetUniformBlockIndex(program, block);
        if (index == GL31.GL_INVALID_INDEX) {
            Luminel.LOGGER.error("The light shader has no uniform block {}; the lights are not drawn", block);
            return false;
        }
        int size = GL31.glGetActiveUniformBlocki(program, index, GL31.GL_UNIFORM_BLOCK_DATA_SIZE);
        if (size > bytes) {
            Luminel.LOGGER.error("The light shader's uniform block {} holds {} bytes where only {} are written; the"
                + " lights are not drawn", block, size, bytes);
            return false;
        }
        return true;
    }

    /** Binds a program's uniform block to a binding point, if the block is there. */
    private static boolean bindBlock(int program, String block, int binding) {
        int index = GL31.glGetUniformBlockIndex(program, block);
        if (index == GL31.GL_INVALID_INDEX) {
            return false;
        }
        GL31.glUniformBlockBinding(program, index, binding);
        return true;
    }
}

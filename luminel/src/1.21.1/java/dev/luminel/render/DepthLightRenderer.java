package dev.luminel.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import dev.luminel.Luminel;
import dev.luminel.backend.Frame;
import dev.luminel.render.ShaderContract.Block;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;

/**
 * The GPU calls of our renderer ({@link DepthLights}) on 1.21.1, which predates the render pipeline API, so the pass
 * is plain OpenGL: a core shader of the game's ({@link LightShaders}), the uniform blocks in GL uniform buffers bound
 * by hand (1.21.1's uniforms know no blocks), and a framebuffer of its own holding only the main target's colour
 * texture, so that the main depth texture is read while drawing into a framebuffer it is not attached to (reading the
 * depth of the framebuffer being drawn into is undefined, and macOS's driver holds to that). The quad goes through the
 * game's projection of the level, view bobbing included. It alone draws the shadows of Sable's ships, which exist on
 * this version alone.
 */
public final class DepthLightRenderer implements DepthGpu {
    /** The vertices of the quad the lights are drawn with: two triangles. */
    private static final int QUAD_VERTICES = 6;
    /** Which of the textures the game hands its shaders is the lightmap: the third, its shaders' Sampler2. */
    private static final int LIGHTMAP_SHADER_TEXTURE = 2;
    /** The bytes of an RGBA8 texel, by which rows of texels are packed. */
    private static final int TEXEL_BYTES = 4;

    private final PassTimer timer = new PassTimer();
    /** The GL uniform buffer of each block, by its ordinal, made as it is first written; 0 until then. */
    private final int[] uniforms = new int[Block.values().length];
    /** The vertex array the quad is drawn with, holding no vertices; 0 until first drawn. */
    private int noVertices;
    /** The framebuffer drawn into, holding only the main colour texture; 0 until first drawn. */
    private int lightTarget;
    /** The id of the colour texture the framebuffer last held, and whether it is complete with it. */
    private int attachedColour = -1;
    private boolean attachedComplete;
    /** The copy of the main colour the shader reads, made at the main target's size; 0 until first drawn. */
    private int sceneCopy;
    private int sceneWidth;
    private int sceneHeight;

    /** A GL texture, RGBA8. */
    private record GlTexture(int id) implements Texture {
        /** The game leaves the pixel store as its last upload set it, so the rows are told to be packed in turn. */
        @Override
        public void write(int x, int y, int width, int height, ByteBuffer texels) {
            GlStateManager._bindTexture(id);
            GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, TEXEL_BYTES);
            GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, x, y, width, height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE,
                texels);
            GlStateManager._bindTexture(0);
        }

        @Override
        public void close() {
            TextureUtil.releaseTextureId(id);
        }
    }

    @Override
    public boolean shipShadows() {
        return true;
    }

    @Override
    public float farDepth() {
        return 1F;
    }

    @Override
    public boolean depthZeroToOne() {
        return false;
    }

    @Override
    public boolean ready(Frame frame) {
        return LightShaders.lights() != null && frame.target().useDepth && attach(frame.target());
    }

    @Override
    public Texture texture(String label, int width, int height, boolean linear) {
        return new GlTexture(rgba8(width, height, linear ? GL11.GL_LINEAR : GL11.GL_NEAREST));
    }

    /** Makes an RGBA8 texture of that size and filtering, clamped to its edges, and leaves it bound. */
    private static int rgba8(int width, int height, int filter) {
        int made = TextureUtil.generateTextureId();
        GlStateManager._bindTexture(made);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, filter);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, filter);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0, GL11.GL_RGBA,
            GL11.GL_UNSIGNED_BYTE, null);
        return made;
    }

    /**
     * The buffer is given the block's full size again each frame, so the driver hands over fresh storage rather than
     * wait for the last frame to finish reading, and filled only as far as written.
     */
    @Override
    public void write(Block block, ByteBuffer written) {
        if (uniforms[block.ordinal()] == 0) {
            uniforms[block.ordinal()] = GlStateManager._glGenBuffers();
        }
        GlStateManager._glBindBuffer(GL31.GL_UNIFORM_BUFFER, uniforms[block.ordinal()]);
        GlStateManager._glBufferData(GL31.GL_UNIFORM_BUFFER, block.bytes(), GL15.GL_STREAM_DRAW);
        GL15.glBufferSubData(GL31.GL_UNIFORM_BUFFER, 0, written);
        GlStateManager._glBindBuffer(GL31.GL_UNIFORM_BUFFER, 0);
    }

    /** The copy is remade at the target's size. */
    @Override
    public void copyScene(Frame frame) {
        RenderTarget target = frame.target();
        if (sceneCopy == 0 || sceneWidth != target.width || sceneHeight != target.height) {
            releaseSceneCopy();
            sceneWidth = target.width;
            sceneHeight = target.height;
            sceneCopy = rgba8(sceneWidth, sceneHeight, GL11.GL_NEAREST);
        }
        int bound = GlStateManager.getBoundFramebuffer();
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, target.frameBufferId);
        GlStateManager._bindTexture(sceneCopy);
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, sceneWidth, sceneHeight);
        GlStateManager._bindTexture(0);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
    }

    /**
     * Draws with the stand-in shader where the frame has a light standing in and that shader loaded, else with the
     * lights'; the program may have been linked again since it loaded, so its blocks are bound each time.
     */
    @Override
    public void draw(Frame frame, Pass pass) {
        boolean standIn = pass.standIn() && LightShaders.standIn() != null;
        ShaderInstance shader = standIn ? LightShaders.standIn() : LightShaders.lights();
        if (!LightShaders.bindBlocks(shader)) {
            return;
        }
        shader.setSampler(ShaderContract.SCENE_SAMPLER, sceneCopy);
        shader.setSampler(ShaderContract.DEPTH_SAMPLER, frame.target().getDepthTextureId());
        shader.setSampler(ShaderContract.VOLUME_SAMPLER, id(pass.volumes()));
        shader.setSampler(ShaderContract.TILE_SAMPLER, id(pass.tiles()));
        shader.setSampler(ShaderContract.LIGHTMAP_SAMPLER, lightmapTexture());
        shader.setSampler(ShaderContract.GAME_LIGHT_SAMPLER, id(pass.gameLight()));
        if (standIn) {
            shader.setSampler(ShaderContract.GAME_LIGHT_WITHOUT_SAMPLER, id(pass.gameLightWithout()));
        }
        shader.PROJECTION_MATRIX.set(RenderSystem.getProjectionMatrix());
        int bound = GlStateManager.getBoundFramebuffer();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, lightTarget);
        for (Block block : Block.values()) {
            GL30.glBindBufferBase(GL31.GL_UNIFORM_BUFFER, LightShaders.binding(block), uniforms[block.ordinal()]);
        }
        GlStateManager._glBindBuffer(GL31.GL_UNIFORM_BUFFER, 0);
        drawQuad(shader, standIn);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
    }

    private static int id(Texture texture) {
        return ((GlTexture) texture).id();
    }

    /**
     * The GL texture of the game's lightmap, a texel for each block and sky light level. The game keeps the texture to
     * itself and hands it to its shaders as their third texture, so it is turned on there as the game does before
     * drawing the level, which also binds it with the filtering the game gives it, and read back; the shaders' third
     * texture is then put back as it was.
     */
    private static int lightmapTexture() {
        int before = RenderSystem.getShaderTexture(LIGHTMAP_SHADER_TEXTURE);
        Minecraft.getInstance().gameRenderer.lightTexture().turnOnLightLayer();
        int lightmap = RenderSystem.getShaderTexture(LIGHTMAP_SHADER_TEXTURE);
        RenderSystem.setShaderTexture(LIGHTMAP_SHADER_TEXTURE, before);
        return lightmap;
    }

    /**
     * Has the light framebuffer hold the main target's colour texture, and answers whether it is complete with it,
     * checked whenever the texture's id changes. The texture is attached again every frame: a resize deletes the
     * target's texture and makes a new one, which the driver may hand the same id, and a framebuffer not bound as a
     * texture is deleted goes on holding the deleted one, so the lights would be drawn where nothing shows them.
     */
    private boolean attach(RenderTarget target) {
        if (lightTarget == 0) {
            lightTarget = GlStateManager.glGenFramebuffers();
        }
        int colour = target.getColorTextureId();
        int bound = GlStateManager.getBoundFramebuffer();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, lightTarget);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
            colour, 0);
        if (colour != attachedColour) {
            attachedColour = colour;
            attachedComplete = complete();
        }
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
        return attachedComplete;
    }

    /** Whether the bound framebuffer is complete, saying so in the log when it is not. */
    private static boolean complete() {
        boolean complete = GlStateManager.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) == GL30.GL_FRAMEBUFFER_COMPLETE;
        if (!complete) {
            Luminel.LOGGER.error("The light framebuffer is incomplete with the main colour texture; the lights are not"
                + " drawn");
        }
        return complete;
    }

    /**
     * Draws the quad, six vertices the vertex shader places from their numbers alone, without depth and without
     * touching alpha, the state set back to the game's defaults afterwards. The lights are screened into one another
     * in the shader, and the quad blended ONE, ONE_MINUS_SRC_COLOR screens them into what the scene left; a frame with
     * a light standing in is drawn unblended, its shader writing the finished colour.
     */
    private void drawQuad(ShaderInstance shader, boolean standIn) {
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.colorMask(true, true, true, false);
        if (standIn) {
            RenderSystem.disableBlend();
        } else {
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR);
        }
        shader.apply();
        if (noVertices == 0) {
            noVertices = GlStateManager._glGenVertexArrays();
        }
        GlStateManager._glBindVertexArray(noVertices);
        GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, QUAD_VERTICES);
        VertexBuffer.unbind();
        shader.clear();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    @Override
    public PassClock clock() {
        return timer;
    }

    /** Frees the framebuffer too, which would otherwise keep the main colour texture alive past a resize. */
    @Override
    public void release() {
        releaseSceneCopy();
        for (int at = 0; at < uniforms.length; at++) {
            if (uniforms[at] != 0) {
                GlStateManager._glDeleteBuffers(uniforms[at]);
                uniforms[at] = 0;
            }
        }
        if (noVertices != 0) {
            GlStateManager._glDeleteVertexArrays(noVertices);
            noVertices = 0;
        }
        if (lightTarget != 0) {
            GlStateManager._glDeleteFramebuffers(lightTarget);
            lightTarget = 0;
        }
        attachedColour = -1;
        attachedComplete = false;
    }

    private void releaseSceneCopy() {
        if (sceneCopy != 0) {
            TextureUtil.releaseTextureId(sceneCopy);
            sceneCopy = 0;
        }
    }
}

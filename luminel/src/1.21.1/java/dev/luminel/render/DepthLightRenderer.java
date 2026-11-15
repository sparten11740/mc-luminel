package dev.luminel.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.luminel.Luminel;
import dev.luminel.api.Light;
import dev.luminel.backend.Backend;
import dev.luminel.backend.DrawnLight;
import dev.luminel.backend.Frame;
import dev.luminel.lights.LightKind;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Set;
import net.minecraft.client.renderer.ShaderInstance;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;

/**
 * Our own backend on 1.21.1: lights the opaque world from its depth buffer alone, in one full-screen pass after the
 * opaque world is drawn, as the 1.21.11 renderer does. Each pixel's position comes back from its depth and the game's
 * projection of the level (view bobbing included, as the depth was drawn with it), inverted in the shader, its normal
 * from the positions of its neighbours, and every light in reach brightens it, screen-blended in the default additive
 * shaping: each light takes its share of the headroom up to white that the scene and the other lights have left, so
 * overlapping lights never push a surface past white, keep their gradients where adding them would clip, and come out
 * the same in any order (see {@link #drawScreen}). 1.21.1 predates the render pipeline API, so the pass is plain
 * OpenGL: a core shader of the game's ({@link LightShaders}), the two uniform blocks in GL uniform buffers bound by
 * hand (1.21.1's uniforms know no blocks), and a framebuffer of its own holding only the main target's colour texture,
 * so that the main depth texture is read while drawing into a framebuffer it is not attached to (reading the depth of
 * the framebuffer being drawn into is undefined, and macOS's driver holds to that). Nothing of the game's own terrain
 * shaders is touched, so it draws the same under Sodium; and knowing nothing but depth, light passes through walls
 * until occlusion is added.
 */
public final class DepthLightRenderer implements Backend {
    /** The depth the depth buffer is cleared to, where nothing was drawn: 1.21.1 draws depth the usual way round. */
    private static final float FAR_DEPTH = 1F;

    private final ShapingSetting shaping;
    private final PassTimer timer = new PassTimer();
    /** The two blocks as written each frame, in the byte order the GPU reads. */
    private final ByteBuffer frameBlock = ByteBuffer.allocateDirect(LightBlocks.FRAME_BYTES)
        .order(ByteOrder.nativeOrder());
    private final ByteBuffer lightsBlock = ByteBuffer.allocateDirect(LightBlocks.LIGHTS_BYTES)
        .order(ByteOrder.nativeOrder());
    /** The GL uniform buffers the blocks are uploaded to, made on the first frame drawn; 0 until then. */
    private int frameBuffer;
    private int lightsBuffer;
    /** The framebuffer drawn into, holding only the main colour texture; 0 until first drawn. */
    private int lightTarget;
    /** The colour texture the framebuffer holds now, and whether it is complete with it; remade on a resize. */
    private int attachedColour = -1;
    private boolean attachedComplete;
    /** The copy of the main colour the hue mode and the surface term read, made at the main target's size; 0 until
     * first needed. */
    private int sceneCopy;
    private int sceneWidth;
    private int sceneHeight;

    public DepthLightRenderer(ShapingSetting shaping) {
        this.shaping = shaping;
    }

    @Override
    public String id() {
        return "depth";
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public int maxLights() {
        return LightBlocks.MAX_LIGHTS;
    }

    @Override
    public Set<Class<? extends Light>> kinds() {
        return LightKind.all();
    }

    @Override
    public void draw(Frame frame, List<? extends DrawnLight> lights) {
        if (lights.isEmpty()) {
            timer.forget();
            return;
        }
        Shaping mode = shaping.current();
        boolean surfaceColour = shaping.surfaceColourNow();
        ShaderInstance shader = LightShaders.of(mode);
        RenderTarget target = frame.target();
        if (shader == null || !target.useDepth || !attach(target) || !LightShaders.bindBlocks(shader)) {
            return;
        }
        upload(frame, lights.subList(0, Math.min(lights.size(), LightBlocks.MAX_LIGHTS)));
        int bound = GlStateManager.getBoundFramebuffer();
        timer.begin();
        if (mode.readsScene() || surfaceColour) {
            copyScene(target);
            shader.setSampler(LightShaders.SCENE_SAMPLER, sceneCopy);
        }
        shader.safeGetUniform(LightShaders.SURFACE_COLOUR).set(surfaceColour ? 1 : 0);
        shader.setSampler(LightShaders.DEPTH_SAMPLER, target.getDepthTextureId());
        shader.PROJECTION_MATRIX.set(RenderSystem.getProjectionMatrix());
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, lightTarget);
        GL30.glBindBufferBase(GL31.GL_UNIFORM_BUFFER, LightShaders.frameBinding(), frameBuffer);
        GL30.glBindBufferBase(GL31.GL_UNIFORM_BUFFER, LightShaders.lightsBinding(), lightsBuffer);
        drawScreen(shader, mode);
        timer.end();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
    }

    @Override
    public String report() {
        return timer.report();
    }

    /**
     * Has the light framebuffer hold the main target's colour texture, attaching it again when the target has been
     * remade (a resize makes a new texture), and answers whether the framebuffer is complete with it.
     */
    private boolean attach(RenderTarget target) {
        int colour = target.getColorTextureId();
        if (colour == attachedColour) {
            return attachedComplete;
        }
        if (lightTarget == 0) {
            lightTarget = GlStateManager.glGenFramebuffers();
        }
        int bound = GlStateManager.getBoundFramebuffer();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, lightTarget);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
            colour, 0);
        attachedComplete = GlStateManager.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) == GL30.GL_FRAMEBUFFER_COMPLETE;
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
        attachedColour = colour;
        if (!attachedComplete) {
            Luminel.LOGGER.error("The light framebuffer is incomplete with the main colour texture; the lights are not"
                + " drawn");
        }
        return attachedComplete;
    }

    /**
     * Writes the two blocks (OpenGL's depth is never zero-to-one) and uploads them, the lights' buffer given its full
     * size again each frame (so the driver hands over fresh storage rather than wait for the last frame to finish
     * reading) and filled only as far as the frame's lights.
     */
    private void upload(Frame frame, List<? extends DrawnLight> taken) {
        if (frameBuffer == 0) {
            frameBuffer = GlStateManager._glGenBuffers();
            lightsBuffer = GlStateManager._glGenBuffers();
        }
        frameBlock.clear();
        LightBlocks.writeFrame(frameBlock, frame.target().width, frame.target().height, taken.size(), false,
            FAR_DEPTH);
        lightsBlock.clear();
        LightBlocks.writeLights(lightsBlock, frame.modelView(), frame.cameraPos(), taken);
        GlStateManager._glBindBuffer(GL31.GL_UNIFORM_BUFFER, frameBuffer);
        GlStateManager._glBufferData(GL31.GL_UNIFORM_BUFFER, frameBlock.flip(), GL15.GL_STREAM_DRAW);
        GlStateManager._glBindBuffer(GL31.GL_UNIFORM_BUFFER, lightsBuffer);
        GlStateManager._glBufferData(GL31.GL_UNIFORM_BUFFER, LightBlocks.LIGHTS_BYTES, GL15.GL_STREAM_DRAW);
        GL15.glBufferSubData(GL31.GL_UNIFORM_BUFFER, 0, lightsBlock.flip());
        GlStateManager._glBindBuffer(GL31.GL_UNIFORM_BUFFER, 0);
    }

    /** Copies the main colour into the scene copy, remade at the target's size, since a pass cannot read what it
     * writes. */
    private void copyScene(RenderTarget target) {
        if (sceneCopy == 0 || sceneWidth != target.width || sceneHeight != target.height) {
            if (sceneCopy != 0) {
                TextureUtil.releaseTextureId(sceneCopy);
            }
            sceneCopy = TextureUtil.generateTextureId();
            sceneWidth = target.width;
            sceneHeight = target.height;
            GlStateManager._bindTexture(sceneCopy);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, sceneWidth, sceneHeight, 0,
                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, null);
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, target.frameBufferId);
        GlStateManager._bindTexture(sceneCopy);
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, sceneWidth, sceneHeight);
        GlStateManager._bindTexture(0);
    }

    /**
     * Draws the shader over the whole screen, as the game draws its blit: a quad from corner to corner, blended into
     * the colour without depth and without touching alpha, the state set back to the game's defaults afterwards. In
     * the additive mode the shader writes the lights already screen-blended among themselves, 1 - prod(1 - light);
     * blended with ONE, ONE_MINUS_SRC_COLOR that gives 1 - (1 - scene) * prod(1 - light), the screen blend of every
     * light with the scene. The scene and hue modes add their summed light as before, scene times the scene's colour
     * (DST_COLOR, ONE), as they do on the other trees.
     */
    private static void drawScreen(ShaderInstance shader, Shaping mode) {
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.colorMask(true, true, true, false);
        RenderSystem.enableBlend();
        switch (mode) {
            case ADDITIVE -> RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR);
            case SCENE -> RenderSystem.blendFunc(GlStateManager.SourceFactor.DST_COLOR, GlStateManager.DestFactor.ONE);
            case HUE -> RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
        }
        shader.apply();
        BufferBuilder quad = RenderSystem.renderThreadTesselator().begin(VertexFormat.Mode.QUADS, LightShaders.FORMAT);
        quad.addVertex(0F, 0F, 0F);
        quad.addVertex(1F, 0F, 0F);
        quad.addVertex(1F, 1F, 0F);
        quad.addVertex(0F, 1F, 0F);
        BufferUploader.draw(quad.buildOrThrow());
        shader.clear();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }
}

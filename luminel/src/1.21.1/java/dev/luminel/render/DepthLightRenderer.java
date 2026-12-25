package dev.luminel.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.luminel.Luminel;
import dev.luminel.backend.Frame;
import dev.luminel.render.ShaderContract.Block;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.joml.Matrix4fc;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL45C;

/**
 * The GPU calls of our renderer ({@link DepthLights}) on 1.21.1, in plain OpenGL as it predates the render pipeline
 * API: a core shader ({@link LightShaders}), the uniform blocks in GL buffers bound by hand, and a framebuffer holding
 * only the main color, so the main depth can be read while drawing: reading the depth of the framebuffer drawn into
 * is undefined, and macOS's driver holds to that. It alone draws the shadows of Sable's ships, which exist on this
 * version alone.
 */
public final class DepthLightRenderer implements DepthGpu {
    /** The vertices of the quad the lights are drawn with: two triangles. */
    private static final int QUAD_VERTICES = 6;
    /** The game's two triangles per quad in its shared index buffer. */
    private static final int QUAD_INDICES = VertexFormat.Mode.QUADS.indexCount(QuadOrder.QUAD_CORNERS);
    /** The vertices of the triangle the hand's lightmap is drawn with, over its whole target. */
    private static final int TRIANGLE_VERTICES = 3;
    private static final int BYTE = 0xFF;
    /** A texel of white, opaque, in any byte order. */
    private static final int WHITE = 0xFFFFFFFF;
    /** What the half target is cleared to before each frame: no light, and a code of 0 for no pixel kept. */
    private static final float[] NOTHING_KEPT = {0F, 0F, 0F, 0F};
    /** What the marks are cleared to before each frame at half: none, the shader's {@code LUMINEL_HALF_NO_MARK}. */
    private static final float[] NOTHING_MARKED = {1F};
    /** The depth range a split frame's near pixels are drawn in: their quad at 0.25, short of the rest's 0.75. */
    private static final double NEAR_MARK = 0.25;
    /** The bytes of an RGBA8 texel, by which rows of texels are packed. */
    private static final int TEXEL_BYTES = 4;

    private final TimerWakeUp wakeUp = new TimerWakeUp();
    private final PassClock timer = new GlPassTimer(PassTimes.PASS, wakeUp);
    private final PassClock translucentTimer = new GlPassTimer(PassTimes.TRANSLUCENTS, wakeUp);
    /** The GL uniform buffer of each block, by its ordinal, made as it is first written; 0 until then. */
    private final int[] uniforms = new int[Block.values().length];
    /** The GPU's facts ({@link DeviceFacts}), read as the first frame is readied; null until then. */
    private GpuFacts facts;
    /** The vertex array the quad is drawn with, holding no vertices; 0 until first drawn. */
    private int noVertices;
    /** The framebuffer drawn into, holding only the main color texture; 0 until first drawn. */
    private int lightTarget;
    /**
     * The framebuffer the game had bound as the moment being drawn began, asked of the driver once, in {@link #ready},
     * as each question makes the CPU wait for the driver's thread on NVIDIA's threaded driver.
     */
    private int momentBound;
    /** The id of the color texture the framebuffer last held, and whether it is complete with it. */
    private int attachedColor = -1;
    private boolean attachedComplete;
    /** The framebuffer overlay quads go into with Fabulous graphics: the main color over the translucents' depth. */
    private int overlayTarget;
    /** The white texel untextured quads sample; null until first drawn. */
    private DynamicTexture whiteTexel;
    /** The ids of the textures it last held, and whether it is complete with them, checked as they change. */
    private int overlayColor = -1;
    private int overlayDepth = -1;
    private boolean overlayComplete;
    /** Where the level's fog started as its translucent terrain was drawn, for the overlay quads drawn after it. */
    private float levelFogStart = Float.MAX_VALUE;
    /** The lightmap the first-person hand is drawn by and the framebuffer holding it; 0 until first drawn. */
    private int handLightmap;
    private int handTarget;
    /** The copy of the main color the shader reads where the driver has no texture barrier. */
    private final SceneCopy sceneCopy = new SceneCopy();
    /** The driver's texture barrier ({@link TextureBarrier}), looked up as the scene is first readied, or null. */
    private Runnable textureBarrier;
    private boolean barrierLookedUp;
    /** The texture the pass reads the scene from this frame: the main color itself or its copy. */
    private int sceneTexture;
    /** Whether that is the main color itself, read behind the barrier. */
    private boolean sceneInPlace;
    /**
     * The half target the first pass is kept in at half the resolution, RGBA16F, the depth a frame split by distance
     * marks its kept pixels in beside it, their framebuffer and size.
     */
    private int halfTexture;
    private int halfMarks;
    private int halfFramebuffer;
    private int halfWidth;
    private int halfHeight;
    /** Whether that framebuffer is complete, checked as it is made. */
    private boolean halfComplete;
    /**
     * The depth in which the shader putting the kept pixels together marks those it leaves to be shaded whole, of the
     * target's size, its framebuffer, which holds the main color beside it, and its size; 0 until first drawn at half.
     */
    private int markDepth;
    private int markFramebuffer;
    private int markWidth;
    private int markHeight;
    /** The id of the color texture that framebuffer last held, and whether it is complete with it. */
    private int markedColor = -1;
    private boolean marksComplete;
    /** The copy of the main depth the second pass reads; 0 until first taken. */
    private int depthCopy;
    /** The depth texture it was made for, with its size, in whose own format it is kept. */
    private int copiedDepth;
    private int depthWidth;
    private int depthHeight;

    private final MaskedPrograms<LateShaders.Late> maskedPrograms = new MaskedPrograms<>(LateShaders.PROGRAMS,
        LightShaders::masked);

    /** A GL texture, RGBA8. */
    private record GlTexture(int id) implements Texture {
        /** The game leaves the pixel store as its last upload set it, so the rows are told to be packed in turn. */
        @Override
        public void write(int level, int x, int y, int width, int height, ByteBuffer texels) {
            GlStateManager._bindTexture(id);
            GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, TEXEL_BYTES);
            PixelUploads.write(level, x, y, width, height, texels);
            GlStateManager._bindTexture(0);
        }

        @Override
        public void close() {
            TextureUtil.releaseTextureId(id);
        }
    }

    /** Load the binding for 4.5 and ARB texture barriers that newer clients already use for direct state access. */
    static void loadDrawClasses() {
        GL45C.class.getName();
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
    public GpuFacts facts() {
        return facts;
    }

    /** The game's own while it draws the level, which is when the lights are drawn. */
    @Override
    public Matrix4fc levelProjection() {
        return RenderSystem.getProjectionMatrix();
    }

    /** Notes which framebuffer the game has bound as the moment about to be drawn begins, to bind it back after. */
    @Override
    public boolean ready(Frame frame) {
        momentBound = GlStateManager.getBoundFramebuffer();
        if (LightShaders.firstPass(DepthGpu.Shading.PLAIN, DepthGpu.VolumeRead.PLAIN) == null
            || !frame.target().useDepth) {
            return false;
        }
        if (facts == null) {
            facts = DeviceFacts.read(frame.target());
        }
        return attach(frame.target());
    }

    @Override
    public Texture texture(String label, int width, int height, boolean linear) {
        return new GlTexture(rgba8(width, height, linear ? GL11.GL_LINEAR : GL11.GL_NEAREST));
    }

    @Override
    public MaskedPrograms<?> maskedPrograms() {
        return maskedPrograms;
    }

    /** Every level is made and the last named, as a texture lacking one its filter may ask for reads black. */
    @Override
    public Texture mippedTexture(String label, int width, int height, int levels) {
        int made = rgba8(width, height, GL11.GL_LINEAR);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, levels - 1);
        for (int level = 1; level < levels; level++) {
            GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, level, GL11.GL_RGBA8, width >> level, height >> level, 0,
                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, null);
        }
        return new GlTexture(made);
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

    /** The buffer is given its full size again each write, so the driver need not wait for the last frame's read. */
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

    /** In place behind the driver's texture barrier where it has one, the copy then freed; else copied. */
    @Override
    public void readyScene(Frame frame) {
        LateShaders.PROGRAMS.frame();
        RenderTarget target = frame.target();
        sceneInPlace = textureBarrier() != null;
        if (sceneInPlace) {
            sceneCopy.release();
            sceneTexture = target.getColorTextureId();
            return;
        }
        sceneCopy.sizeTo(target.width, target.height);
        sceneTexture = sceneCopy.id;
        int bound = momentBound;
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, target.frameBufferId);
        GlStateManager._bindTexture(sceneCopy.id);
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, sceneCopy.width, sceneCopy.height);
        GlStateManager._bindTexture(0);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
    }

    /** The driver's texture barrier, looked up once, or null for none. */
    private Runnable textureBarrier() {
        if (!barrierLookedUp) {
            barrierLookedUp = true;
            textureBarrier = TextureBarrier.find();
        }
        return textureBarrier;
    }

    /** A copy of the main color for the shader to read, remade at the target's size; 0 until first taken. */
    private static final class SceneCopy {
        private int id;
        private int width;
        private int height;

        void sizeTo(int targetWidth, int targetHeight) {
            if (id == 0 || width != targetWidth || height != targetHeight) {
                release();
                width = targetWidth;
                height = targetHeight;
                id = rgba8(width, height, GL11.GL_NEAREST);
            }
        }

        void release() {
            if (id != 0) {
                TextureUtil.releaseTextureId(id);
                id = 0;
            }
        }
    }

    /** With Fabulous graphics. */
    @Override
    public boolean shaderTransparency() {
        return Minecraft.useShaderTransparency();
    }

    @Override
    public boolean translucentsComposited() {
        return shaderTransparency();
    }

    /**
     * Their own target is the game's from frame to frame, so its depth needs no keeping; the fog's start is kept in
     * its place, which the game puts out of reach before the level's end.
     */
    @Override
    public void keepTranslucentDepth(Frame frame) {
        levelFogStart = RenderSystem.getShaderFogStart();
    }

    /** Not while the second pass's shader is missing. */
    @Override
    public boolean translucentsFollow() {
        return LightShaders.translucent(DepthGpu.VolumeRead.PLAIN) != null;
    }

    /** As late as that, so that the particles NeoForge draws before the translucent terrain are left alone. */
    @Override
    public boolean copiesDepthBeforeTranslucents() {
        return true;
    }

    /** From the sections the game is about to draw the translucent terrain of ({@link TranslucentTerrain}). */
    @Override
    public boolean translucentsNear(Reaches reaches) {
        return TranslucentTerrain.near(reaches);
    }

    @Override
    public void flush() {
        GL11.glFlush();
    }

    /**
     * The copy is remade for another depth texture or size, in that texture's format, so depths compare exactly. None
     * is taken where translucents have a target of their own, as the main target's depth then stays as it was.
     */
    @Override
    public void copyDepth(Frame frame) {
        if (shaderTransparency()) {
            return;
        }
        RenderTarget target = frame.target();
        int depth = target.getDepthTextureId();
        if (depthCopy == 0 || copiedDepth != depth || depthWidth != target.width || depthHeight != target.height) {
            releaseDepthCopy();
            copiedDepth = depth;
            depthWidth = target.width;
            depthHeight = target.height;
            depthCopy = depthLike(depth, depthWidth, depthHeight);
        }
        int bound = momentBound;
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, target.frameBufferId);
        GlStateManager._bindTexture(depthCopy);
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, depthWidth, depthHeight);
        GlStateManager._bindTexture(0);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
    }

    /** Makes a texture in a depth texture's own format, with or without stencil, read texel by texel. */
    private static int depthLike(int depth, int width, int height) {
        GlStateManager._bindTexture(depth);
        int format = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_INTERNAL_FORMAT);
        boolean stencil = format == GL30.GL_DEPTH24_STENCIL8 || format == GL30.GL_DEPTH32F_STENCIL8;
        int made = TextureUtil.generateTextureId();
        GlStateManager._bindTexture(made);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, format, width, height, 0,
            stencil ? GL30.GL_DEPTH_STENCIL : GL11.GL_DEPTH_COMPONENT,
            stencil ? stencilType(format) : GL11.GL_FLOAT, null);
        return made;
    }

    /** The type of the texels of a depth format with stencil, as OpenGL asks for one made empty. */
    private static int stencilType(int format) {
        return format == GL30.GL_DEPTH24_STENCIL8 ? GL30.GL_UNSIGNED_INT_24_8 : GL30.GL_FLOAT_32_UNSIGNED_INT_24_8_REV;
    }

    /** The plain shader where the frame's own has not loaded. */
    @Override
    public DepthGpu.Shading drawnBy(DepthGpu.Shading shading) {
        return LightShaders.firstPass(shading, DepthGpu.VolumeRead.PLAIN) != null ? shading : DepthGpu.Shading.PLAIN;
    }

    /**
     * By the shader drawnBy gives; a frame split by distance its near pixels first, by the once variant, unless that
     * has not loaded, and the rest by its own shader past their marks.
     */
    @Override
    public Drawn draw(Frame frame, Pass pass) {
        DepthGpu.Shading shading = drawnBy(pass.shading());
        List<ShaderInstance> masked = pass.masked() == null ? null : masked(pass.masked());
        boolean split = pass.split() && shading.once() != shading
            && LightShaders.firstPass(shading.once(), DepthGpu.VolumeRead.PLAIN) != null;
        boolean standIn = shading.standsIn();
        if (sceneInPlace) {
            textureBarrier.run();
        }
        HalfShaders half = pass.half() ? new HalfShaders(
            masked != null ? masked.get(0) : LightShaders.half(shading, pass.reads(), DepthGpu.HalfStep.KEEP),
            split ? LightShaders.half(shading.once(), pass.reads(), DepthGpu.HalfStep.KEEP) : null,
            LightShaders.half(shading, pass.reads(), pass.composite()),
            masked != null ? masked.get(1) : LightShaders.half(shading, pass.reads(), DepthGpu.HalfStep.FILL)) : null;
        if (half != null && half.loaded() && halfTargetComplete(frame.target(), pass.spacing())
            && marksComplete(frame.target())) {
            drawHalf(frame.target(), pass, half, standIn);
            return new Drawn(true, half.keptNear() != null);
        }
        ShaderInstance shader = masked != null && !pass.half() ? masked.get(0)
            : LightShaders.firstPass(shading, pass.reads());
        ShaderInstance near = split ? LightShaders.firstPass(shading.once(), pass.reads()) : null;
        boolean marked = near != null && marksComplete(frame.target());
        if (marked) {
            readSurfaces(near, pass, standIn);
            draw(frame.target(), pass, near, markFramebuffer, Written.NEAR);
            near.setSampler(ShaderContract.SCENE_SAMPLER, 0);
        }
        Written written = marked ? Written.FAR
            : shading == DepthGpu.Shading.PLAIN ? Written.SCREENED : Written.WHOLE;
        readSurfaces(shader, pass, standIn);
        draw(frame.target(), pass, shader, marked ? markFramebuffer : lightTarget, written);
        shader.setSampler(ShaderContract.SCENE_SAMPLER, 0);
        return new Drawn(false, marked);
    }

    /** Gives a first-pass shader what it reads a surface's color by, and the stand-in shader the second grid. */
    private void readSurfaces(ShaderInstance shader, Pass pass, boolean standIn) {
        shader.setSampler(ShaderContract.SCENE_SAMPLER, sceneTexture);
        int lightmap = lightmapTexture();
        shader.setSampler(ShaderContract.LIGHTMAP_SAMPLER, lightmap);
        shader.setSampler(ShaderContract.STEADY_LIGHTMAP_SAMPLER, SteadyLightmap.lightmap(lightmap));
        shader.setSampler(ShaderContract.GAME_LIGHT_SAMPLER, id(pass.gameLight()));
        shader.setSampler(ShaderContract.SURFACE_SAMPLER, id(pass.surfaces()));
        shader.setSampler(ShaderContract.SURFACE_PALETTE_SAMPLER, id(pass.palette()));
        if (standIn) {
            shader.setSampler(ShaderContract.GAME_LIGHT_WITHOUT_SAMPLER, id(pass.gameLightWithout()));
        }
    }

    /** The shaders drawing lights through their masks in a form, null where not compiled. */
    private static List<ShaderInstance> masked(Masked form) {
        return LightShaders.masked(form).stream().map(LateShaders::shader).toList();
    }

    /**
     * The shaders of a first pass at half the resolution, each null while it has not loaded: that keeping pixels, the
     * once variant keeping those near the camera in a frame split by distance, null in any other, and those putting
     * them together and filling in.
     */
    private record HalfShaders(ShaderInstance kept, ShaderInstance keptNear, ShaderInstance together,
        ShaderInstance fill) {
        boolean loaded() {
            return kept != null && together != null && fill != null;
        }
    }

    /**
     * The first pass at only some pixels: every spacing-th of every spacing-th row shaded into the half target, which
     * is cleared first, in a frame split by distance those near the camera first, marked, and the rest past the marks;
     * every pixel given its finished color from it, unblended, by the shader putting it together, which marks those it
     * leaves in the marks, cleared first; and those shaded whole, behind a barrier of their own where the scene is read
     * in place, as that shader has written it.
     */
    private void drawHalf(RenderTarget target, Pass pass, HalfShaders half, boolean standIn) {
        ShaderInstance kept = half.kept();
        ShaderInstance together = half.together();
        ShaderInstance fill = half.fill();
        readSurfaces(kept, pass, standIn);
        readSurfaces(together, pass, standIn);
        readSurfaces(fill, pass, standIn);
        together.setSampler(ShaderContract.HALF_LIGHT_SAMPLER, halfTexture);
        if (half.keptNear() != null) {
            readSurfaces(half.keptNear(), pass, standIn);
            drawKept(target, pass, half.keptNear(), Written.KEPT_NEAR);
            half.keptNear().setSampler(ShaderContract.SCENE_SAMPLER, 0);
        }
        drawKept(target, pass, kept, half.keptNear() != null ? Written.KEPT_FAR : Written.KEPT);
        draw(target, pass, together, markFramebuffer, Written.MARKING);
        if (sceneInPlace) {
            textureBarrier.run();
        }
        draw(target, pass, fill, markFramebuffer, Written.FILLING);
        kept.setSampler(ShaderContract.SCENE_SAMPLER, 0);
        together.setSampler(ShaderContract.SCENE_SAMPLER, 0);
        fill.setSampler(ShaderContract.SCENE_SAMPLER, 0);
    }

    /** Shades the kept pixels into the half target by that shader, the viewport set back. */
    private void drawKept(RenderTarget target, Pass pass, ShaderInstance kept, Written written) {
        int x = GlStateManager.Viewport.x();
        int y = GlStateManager.Viewport.y();
        int width = GlStateManager.Viewport.width();
        int height = GlStateManager.Viewport.height();
        RenderSystem.viewport(0, 0, halfWidth, halfHeight);
        draw(target, pass, kept, halfFramebuffer, written);
        RenderSystem.viewport(x, y, width, height);
    }

    /**
     * Makes the half target, its marks and their framebuffer at the target's size over the kept pixels' spacing,
     * rounded up, as that changes; answers whether the framebuffer is complete.
     */
    private boolean halfTargetComplete(RenderTarget target, int spacing) {
        int halfW = LightDetail.kept(target.width, spacing);
        int halfH = LightDetail.kept(target.height, spacing);
        if (halfFramebuffer == 0 || halfW != halfWidth || halfH != halfHeight) {
            releaseHalf();
            halfWidth = halfW;
            halfHeight = halfH;
            halfTexture = TextureUtil.generateTextureId();
            GlStateManager._bindTexture(halfTexture);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, halfW, halfH, 0, GL11.GL_RGBA,
                GL11.GL_FLOAT, null);
            GlStateManager._bindTexture(0);
            halfMarks = marksTexture(halfW, halfH);
            halfFramebuffer = GlStateManager.glGenFramebuffers();
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, halfFramebuffer);
            GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
                halfTexture, 0);
            GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D,
                halfMarks, 0);
            halfComplete = complete();
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, momentBound);
        }
        return halfComplete;
    }

    /** Whether the target as last made is incomplete, so that every pixel is shaded. */
    @Override
    public boolean halfRefused() {
        return halfFramebuffer != 0 && !halfComplete;
    }

    /** Frees the half target and its framebuffer. */
    private void releaseHalf() {
        if (halfFramebuffer != 0) {
            GlStateManager._glDeleteFramebuffers(halfFramebuffer);
            TextureUtil.releaseTextureId(halfTexture);
            TextureUtil.releaseTextureId(halfMarks);
            halfFramebuffer = 0;
            halfTexture = 0;
            halfMarks = 0;
        }
    }

    /**
     * Makes the marks, a depth texture of the target's size, and their framebuffer as that changes, the main color
     * attached beside them every frame as the light framebuffer's is; answers whether it is complete, checked as
     * either changes.
     */
    private boolean marksComplete(RenderTarget target) {
        if (markFramebuffer == 0 || target.width != markWidth || target.height != markHeight) {
            releaseMarks();
            markWidth = target.width;
            markHeight = target.height;
            markDepth = marksTexture(markWidth, markHeight);
            markFramebuffer = GlStateManager.glGenFramebuffers();
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, markFramebuffer);
            GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D,
                markDepth, 0);
            markedColor = -1;
        }
        int color = target.getColorTextureId();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, markFramebuffer);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
            color, 0);
        if (color != markedColor) {
            markedColor = color;
            marksComplete = complete();
        }
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, momentBound);
        return marksComplete;
    }

    /** Makes a depth texture of marks, 32-bit float, read texel by texel. */
    private static int marksTexture(int width, int height) {
        int made = TextureUtil.generateTextureId();
        GlStateManager._bindTexture(made);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_DEPTH_COMPONENT32F, width, height, 0,
            GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, null);
        GlStateManager._bindTexture(0);
        return made;
    }

    /** Frees the marks and their framebuffer. */
    private void releaseMarks() {
        if (markFramebuffer != 0) {
            GlStateManager._glDeleteFramebuffers(markFramebuffer);
            TextureUtil.releaseTextureId(markDepth);
            markFramebuffer = 0;
            markDepth = 0;
        }
    }

    /**
     * With Fabulous graphics into the translucents' own target, told from the main target's depth behind them: the
     * light framebuffer holds that target's color meanwhile.
     */
    @Override
    public Resolution drawTranslucents(Frame frame, Pass pass) {
        ShaderInstance shader = pass.masked() != null && !pass.half() ? masked(pass.masked()).get(0)
            : LightShaders.translucent(pass.reads());
        if (shader == null) {
            return Resolution.NONE;
        }
        if (!shaderTransparency()) {
            return drawTranslucents(frame.target(), depthCopy, pass, shader);
        }
        RenderTarget own = Minecraft.getInstance().levelRenderer.getTranslucentTarget();
        if (own == null || !own.useDepth) {
            return Resolution.NONE;
        }
        attachColor(own.getColorTextureId());
        Resolution drawn = drawTranslucents(own, frame.target().getDepthTextureId(), pass, shader);
        attachColor(frame.target().getColorTextureId());
        return drawn;
    }

    /**
     * The second pass into the color the light framebuffer holds, of {@code into}, whose depth it reads against the
     * one before the translucents: at only some pixels where the pass asks and its shaders have loaded, those kept,
     * then put together and screened in by a shader filling in its own; else whole. Answers which it was.
     */
    private Resolution drawTranslucents(RenderTarget into, int depthBefore, Pass pass, ShaderInstance whole) {
        List<ShaderInstance> half = pass.masked() != null ? masked(pass.masked())
            : Arrays.asList(LightShaders.translucentKept(pass.reads()),
                LightShaders.translucentComposite(pass.reads()));
        if (pass.half() && !half.contains(null) && halfTargetComplete(into, pass.spacing())) {
            ShaderInstance kept = half.get(0);
            ShaderInstance together = half.get(1);
            kept.setSampler(ShaderContract.DEPTH_BEFORE_SAMPLER, depthBefore);
            together.setSampler(ShaderContract.DEPTH_BEFORE_SAMPLER, depthBefore);
            together.setSampler(ShaderContract.HALF_LIGHT_SAMPLER, halfTexture);
            drawKept(into, pass, kept, Written.KEPT);
            draw(into, pass, together, Written.SCREENED);
            return Resolution.HALF;
        }
        whole.setSampler(ShaderContract.DEPTH_BEFORE_SAMPLER, depthBefore);
        draw(into, pass, whole, Written.SCREENED);
        return Resolution.FULL;
    }

    /**
     * Draws the quad into the color the light framebuffer holds by a shader given what else it reads, the depth read
     * being that of {@code target}; the blocks are bound each time, as the program may have been linked again since
     * it loaded.
     */
    private void draw(RenderTarget target, Pass pass, ShaderInstance shader, Written written) {
        draw(target, pass, shader, lightTarget, written);
    }

    /** Draws the quad as the other draw does, into the framebuffer given. */
    private void draw(RenderTarget target, Pass pass, ShaderInstance shader, int into, Written written) {
        if (!LightShaders.bindBlocks(shader)) {
            return;
        }
        shader.setSampler(ShaderContract.DEPTH_SAMPLER, target.getDepthTextureId());
        shader.setSampler(ShaderContract.VOLUME_SAMPLER, id(pass.volumes()));
        shader.setSampler(ShaderContract.TILE_SAMPLER, id(pass.tiles()));
        if (pass.masked() != null) {
            shader.setSampler(ShaderContract.MASK_SAMPLER, id(pass.masks()));
        }
        shader.PROJECTION_MATRIX.set(RenderSystem.getProjectionMatrix());
        setFog(shader);
        int bound = momentBound;
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, into);
        for (Block block : Block.values()) {
            GL30.glBindBufferBase(GL31.GL_UNIFORM_BUFFER, LightShaders.binding(block), uniforms[block.ordinal()]);
        }
        GlStateManager._glBindBuffer(GL31.GL_UNIFORM_BUFFER, 0);
        drawQuad(shader, written);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
    }

    /** Hands the shader the fog the game drew the level with, which its own shaders take the same way. */
    private static void setFog(ShaderInstance shader) {
        if (shader.FOG_START == null || shader.FOG_END == null || shader.FOG_COLOR == null
            || shader.FOG_SHAPE == null) {
            return;
        }
        shader.FOG_START.set(RenderSystem.getShaderFogStart());
        shader.FOG_END.set(RenderSystem.getShaderFogEnd());
        shader.FOG_COLOR.set(RenderSystem.getShaderFogColor());
        shader.FOG_SHAPE.set(RenderSystem.getShaderFogShape().getIndex());
    }

    private static int id(Texture texture) {
        return ((GlTexture) texture).id();
    }

    /**
     * The GL texture of the game's lightmap, which the game hands only to its shaders, as their third texture: turned
     * on there as the game does, with its filtering, read back, and the third texture put back as it was.
     */
    private static int lightmapTexture() {
        int before = RenderSystem.getShaderTexture(HandLight.LIGHTMAP_SHADER_TEXTURE);
        Minecraft.getInstance().gameRenderer.lightTexture().turnOnLightLayer();
        int lightmap = RenderSystem.getShaderTexture(HandLight.LIGHTMAP_SHADER_TEXTURE);
        RenderSystem.setShaderTexture(HandLight.LIGHTMAP_SHADER_TEXTURE, before);
        return lightmap;
    }

    /**
     * Attaches the main color texture to the light framebuffer every frame, as a resize may give a new texture the old
     * id while the framebuffer still holds the deleted one; answers whether it is complete, checked as the id changes.
     */
    private boolean attach(RenderTarget target) {
        if (lightTarget == 0) {
            lightTarget = GlStateManager.glGenFramebuffers();
        }
        int color = target.getColorTextureId();
        int bound = momentBound;
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, lightTarget);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
            color, 0);
        if (color != attachedColor) {
            attachedColor = color;
            attachedComplete = complete();
        }
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
        return attachedComplete;
    }

    /** Has the light framebuffer hold a color texture of the main one's size and format. */
    private void attachColor(int color) {
        int bound = momentBound;
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, lightTarget);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
            color, 0);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
    }

    /** Whether the bound framebuffer is complete, saying so in the log when it is not. */
    private static boolean complete() {
        boolean complete = GlStateManager.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) == GL30.GL_FRAMEBUFFER_COMPLETE;
        if (!complete) {
            Luminel.LOGGER.error("The light framebuffer is incomplete with the main color texture; the lights are not"
                + " drawn");
        }
        return complete;
    }

    /**
     * How the quad's color goes into what it is drawn into, and how it meets the marks' depth: written, cleared first
     * and every pixel passing (GL_ALWAYS); where the quad lies past a mark (GL_GREATER); or short of every mark
     * (GL_LESS), the marks left as they are; else not at all.
     */
    private enum Written {
        /** Screened into the scene's color, alpha left alone. */
        SCREENED(false, 0),
        /** The finished color written as it is, alpha left alone. */
        WHOLE(false, 0),
        /** All four channels written as they are, into the half target, cleared first. */
        KEPT(true, 0),
        /** The finished color written as it is, and the marks' depth beside it. */
        MARKING(false, GL11.GL_ALWAYS),
        /** The finished color written as it is where the quad lies past a mark. */
        FILLING(false, GL11.GL_GREATER),
        /** A frame split by distance: the finished color of the pixels near the camera, marked by the quad's depth. */
        NEAR(false, GL11.GL_ALWAYS),
        /** That frame's other pixels, short of every mark. */
        FAR(false, GL11.GL_LESS),
        /** As those two, kept at half the resolution: the half target cleared first, then the rest past its marks. */
        KEPT_NEAR(true, GL11.GL_ALWAYS),
        KEPT_FAR(true, GL11.GL_LESS);

        /** Whether it writes all four channels into the half target, and its test against the marks, or 0 for none. */
        final boolean kept;
        final int marks;

        Written(boolean kept, int marks) {
            this.kept = kept;
            this.marks = marks;
        }
    }

    /**
     * Draws the quad as {@code written} says, touching no depth but the marks'; the state is set back to the game's
     * defaults.
     */
    private void drawQuad(ShaderInstance shader, Written written) {
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.colorMask(true, true, true, written.kept);
        if (written.kept && written.marks != GL11.GL_LESS) {
            GL30.glClearBufferfv(GL11.GL_COLOR, 0, NOTHING_KEPT);
        }
        if (written.marks != 0) {
            markedDepth(written.marks);
        }
        boolean near = written == Written.NEAR || written == Written.KEPT_NEAR;
        if (near) {
            GL11.glDepthRange(NEAR_MARK, NEAR_MARK);
        }
        try {
            drawVertices(shader, QUAD_VERTICES, written == Written.SCREENED);
        } finally {
            restoreAfterDraw(near);
        }
    }

    /** Puts back what a draw of the lights set, the depth range too after near pixels, even if the draw threw. */
    private static void restoreAfterDraw(boolean near) {
        if (near) {
            GL11.glDepthRange(0.0, 1.0);
        }
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    /** Sets the depth test for the marks, which a test passing every pixel clears and writes, any other leaves. */
    private static void markedDepth(int test) {
        RenderSystem.enableDepthTest();
        if (test == GL11.GL_ALWAYS) {
            RenderSystem.depthMask(true);
            GL30.glClearBufferfv(GL11.GL_DEPTH, 0, NOTHING_MARKED);
        }
        RenderSystem.depthFunc(test);
    }

    /** Draws that many vertices as triangles by a shader that places them itself, from no vertex buffer. */
    private void drawVertices(ShaderInstance shader, int vertices, boolean screened) {
        shader.apply();
        GameBlend.restore();
        if (!screened) {
            RenderSystem.disableBlend();
        } else {
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR);
        }
        if (noVertices == 0) {
            noVertices = GlStateManager._glGenVertexArrays();
        }
        GlStateManager._glBindVertexArray(noVertices);
        GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, vertices);
        VertexBuffer.unbind();
        shader.clear();
    }

    /** The particle shader reads the pass's textures and the blocks as last written, bound again as particles draw. */
    @Override
    public void lightParticles(Pass pass) {
        ParticleLights.light(pass == null ? null : shader -> readLights(shader, pass));
    }

    @Override
    public int particleBatchesSwapped() {
        return ParticleLights.takeSwapped();
    }

    /** None are drawn before the lights, so none are marked. */
    @Override
    public boolean markedParticlesDrawn() {
        return false;
    }

    @Override
    public int handLightmapSwaps() {
        return HandLight.takeSwapped();
    }

    /** Every particle is drawn once the lights are, reading the frame's own blocks. */
    @Override
    public void particlesSeenFrom(double x, double y, double z) {
    }

    /** Gives a shader adding the lights the pass's textures, the steady lightmap and the blocks as last written. */
    private void readLights(ShaderInstance shader, Pass pass) {
        for (String sampler : ShaderContract.particleSamplers()) {
            shader.setSampler(sampler, id(pass.particleTexture(sampler)));
        }
        shader.setSampler(ShaderContract.STEADY_LIGHTMAP_SAMPLER, SteadyLightmap.lightmap(lightmapTexture()));
        for (Block block : LightShaders.LIT_POINT_BLOCKS) {
            GL30.glBindBufferBase(GL31.GL_UNIFORM_BUFFER, LightShaders.binding(block), uniforms[block.ordinal()]);
        }
        GlStateManager._glBindBuffer(GL31.GL_UNIFORM_BUFFER, 0);
    }

    /**
     * Uploaded once and drawn into the level's current target, run by run, by Luminel's quad shader
     * ({@link LightShaders#quads}), each run sampling its texture or a white texel, the fog pushed out of reach where
     * unfogged; none while that shader has not loaded. The state is set back to the game's defaults, and its first
     * shader texture to the one it held. Overlay quads with Fabulous graphics go into the main color against the depth
     * of the translucents' own target, which holds the main target's and theirs.
     */
    @Override
    public void drawQuads(Frame frame, ByteBuffer corners, List<QuadRun> runs, boolean fogged, boolean overlay) {
        if (runs.isEmpty() || LightShaders.quads() == null) {
            return;
        }
        int white = whiteTexel().getId();
        ShaderInstance shader = RenderSystem.getShader();
        int texture = RenderSystem.getShaderTexture(0);
        int bound = momentBound;
        float fogStart = RenderSystem.getShaderFogStart();
        if (overlay && shaderTransparency()) {
            bindOverTranslucents(frame.target(), bound);
            RenderSystem.setShaderFogStart(levelFogStart);
        }
        if (!fogged) {
            RenderSystem.setShaderFogStart(Float.MAX_VALUE);
        }
        RenderSystem.setShader(LightShaders::quads);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.colorMask(true, true, true, false);
        try {
            VertexBuffer vertices = DefaultVertexFormat.POSITION_TEX_COLOR.getImmediateDrawVertexBuffer();
            vertices.bind();
            uploadQuads(vertices, corners);
            VertexFormat.IndexType indices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS).type();
            for (QuadRun run : runs) {
                drawRun(run, white, indices);
            }
        } finally {
            VertexBuffer.unbind();
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderTexture(0, texture);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.setShaderFogStart(fogStart);
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
        }
    }

    /** Uploads the sorted batch, including quads with missing textures, so each run keeps its original offset. */
    private static void uploadQuads(VertexBuffer vertices, ByteBuffer corners) {
        //? if >=1.21.1 {
        BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,
            DefaultVertexFormat.POSITION_TEX_COLOR);
        //?} else {
        /*BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        *///?}
        for (int at = 0; at < corners.limit(); at += QuadOrder.CORNER_BYTES) {
            int color = at + QuadOrder.COLOR_AT;
            int uv = at + QuadOrder.UV_AT;
            //? if >=1.21.1 {
            builder.addVertex(corners.getFloat(at), corners.getFloat(at + Float.BYTES),
                corners.getFloat(at + 2 * Float.BYTES)).setUv(corners.getFloat(uv), corners.getFloat(uv + Float.BYTES))
                .setColor(corners.get(color) & BYTE, corners.get(color + 1) & BYTE, corners.get(color + 2) & BYTE,
                    corners.get(color + 3) & BYTE);
            //?} else {
            /*builder.vertex(corners.getFloat(at), corners.getFloat(at + Float.BYTES),
                corners.getFloat(at + 2 * Float.BYTES)).uv(corners.getFloat(uv), corners.getFloat(uv + Float.BYTES))
                .color(corners.get(color) & BYTE, corners.get(color + 1) & BYTE, corners.get(color + 2) & BYTE,
                    corners.get(color + 3) & BYTE).endVertex();
            *///?}
        }
        //? if >=1.21.1 {
        vertices.upload(builder.buildOrThrow());
        //?} else {
        /*vertices.upload(builder.end());
        *///?}
    }

    /** Draws a run with its texture or the white texel, using the shared buffer's index type even for small runs. */
    private static void drawRun(QuadRun run, int white, VertexFormat.IndexType indices) {
        RenderSystem.setShaderTexture(0, run.texture() == null ? white : run.texture().getId());
        ShaderInstance shader = RenderSystem.getShader();
        //? if >=1.21.1 {
        shader.setDefaultUniforms(VertexFormat.Mode.QUADS, RenderSystem.getModelViewMatrix(),
            RenderSystem.getProjectionMatrix(), Minecraft.getInstance().getWindow());
        //?} else {
        /*QuadUniforms.apply(shader);
        *///?}
        shader.apply();
        GameBlend.restore();
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        try {
            GlStateManager._drawElements(VertexFormat.Mode.QUADS.asGLMode, run.quads() * QUAD_INDICES, indices.asGLType,
                (long) run.first() * QUAD_INDICES * indices.bytes);
        } finally {
            shader.clear();
        }
    }

    /** The white texel untextured quads sample, made as first asked. */
    private DynamicTexture whiteTexel() {
        if (whiteTexel == null) {
            NativeImage texel = new NativeImage(1, 1, false);
            texel.setPixelRGBA(0, 0, WHITE);
            whiteTexel = new DynamicTexture(texel);
        }
        return whiteTexel;
    }

    /**
     * Binds a framebuffer of the main color over the depth of the translucents' own target, attached every frame as
     * a resize makes both anew; the framebuffer bound before stays where that target is missing or does not fit.
     */
    private void bindOverTranslucents(RenderTarget target, int bound) {
        RenderTarget own = Minecraft.getInstance().levelRenderer.getTranslucentTarget();
        if (own == null || !own.useDepth || own.width != target.width || own.height != target.height) {
            return;
        }
        if (overlayTarget == 0) {
            overlayTarget = GlStateManager.glGenFramebuffers();
        }
        int color = target.getColorTextureId();
        int depth = own.getDepthTextureId();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, overlayTarget);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
            color, 0);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D,
            depth, 0);
        if (color != overlayColor || depth != overlayDepth) {
            overlayColor = color;
            overlayDepth = depth;
            overlayComplete = GlStateManager.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER)
                == GL30.GL_FRAMEBUFFER_COMPLETE;
        }
        if (!overlayComplete) {
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
        }
    }

    @Override
    public PassClock clock() {
        return timer;
    }

    /**
     * The hand's lightmap is drawn now, from the game's and the blocks as last written, a triangle over all of it; the
     * framebuffer, the viewport and the state are set back.
     */
    @Override
    public boolean lightHand(Pass pass) {
        ShaderInstance shader = LightShaders.hand();
        if (pass == null || shader == null || !LightShaders.bindBlocks(shader, LightShaders.LIT_POINT_BLOCKS)) {
            HandLight.light(0);
            return false;
        }
        int bound = momentBound;
        int x = GlStateManager.Viewport.x();
        int y = GlStateManager.Viewport.y();
        int width = GlStateManager.Viewport.width();
        int height = GlStateManager.Viewport.height();
        shader.setSampler(ShaderContract.LIGHTMAP_SAMPLER, lightmapTexture());
        readLights(shader, pass);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, handTarget());
        RenderSystem.viewport(0, 0, GameLight.LEVELS, GameLight.LEVELS);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        drawVertices(shader, TRIANGLE_VERTICES, false);
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.viewport(x, y, width, height);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
        HandLight.light(handLightmap);
        return true;
    }

    /** The framebuffer holding the hand's lightmap, both made as first asked for. */
    private int handTarget() {
        if (handTarget == 0) {
            handLightmap = rgba8(GameLight.LEVELS, GameLight.LEVELS, GL11.GL_LINEAR);
            GlStateManager._bindTexture(0);
            handTarget = GlStateManager.glGenFramebuffers();
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, handTarget);
            GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
                handLightmap, 0);
        }
        return handTarget;
    }

    @Override
    public PassClock translucentClock() {
        return translucentTimer;
    }

    /** Frees the framebuffer too, which would otherwise keep the main color texture alive past a resize. */
    @Override
    public void release() {
        releaseCopies();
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
        if (overlayTarget != 0) {
            GlStateManager._glDeleteFramebuffers(overlayTarget);
            overlayTarget = 0;
            overlayColor = -1;
            overlayDepth = -1;
        }
        if (whiteTexel != null) {
            whiteTexel.close();
            whiteTexel = null;
        }
        HandLight.light(0);
        if (handTarget != 0) {
            GlStateManager._glDeleteFramebuffers(handTarget);
            TextureUtil.releaseTextureId(handLightmap);
            handTarget = 0;
            handLightmap = 0;
        }
        attachedColor = -1;
        attachedComplete = false;
    }

    @Override
    public void releaseCopies() {
        releaseHalf();
        releaseMarks();
        sceneCopy.release();
        releaseDepthCopy();
    }

    private void releaseDepthCopy() {
        if (depthCopy != 0) {
            TextureUtil.releaseTextureId(depthCopy);
            depthCopy = 0;
        }
    }

}

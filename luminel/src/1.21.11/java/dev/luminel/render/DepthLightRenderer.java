package dev.luminel.render;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import dev.luminel.Luminel;
import dev.luminel.backend.Frame;
import dev.luminel.render.ShaderContract.Block;
import it.unimi.dsi.fastutil.longs.LongIterators;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
//? if <26.3 {
import java.util.EnumSet;
import java.util.Set;
//?}
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
//? if <26.2 {
import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.OptionalInt;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
//?} else {
/*import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.PrimitiveTopology;
import java.util.Optional;
import org.joml.Vector4f;
import org.joml.Vector4fc;
*///?}

/**
 * The GPU calls of our renderer ({@link DepthLights}) on the game's GPU API from 1.21.11, by the pipelines of
 * {@link LightPipelines}; the quad goes through the game's own projection buffer, which carries the view bobbing the
 * depth was drawn with. 26.3's API moved to {@code com.mojang.renderpearl}, a rename luminel/stonecutter.gradle.kts
 * makes.
 */
public final class DepthLightRenderer implements DepthGpu {
    /** The vertices of the quad the lights are drawn with: two triangles. */
    private static final int QUAD_VERTICES = 6;
    /** The usage of a texture to sample that is copied or written into. */
    private static final int SAMPLED_COPY_USAGE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING;
    /** The usage of a texture to sample that is drawn into. */
    private static final int DRAWN_INTO_USAGE = GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING;
    /** The vertices of the triangle the hand's lightmap is drawn with, over its whole target. */
    static final int TRIANGLE_VERTICES = 3;
    /** The usage of the depth's copy, which overlay quads are tested against too. */
    private static final int DEPTH_COPY_USAGE = SAMPLED_COPY_USAGE | GpuTexture.USAGE_RENDER_ATTACHMENT;
    //? if <26.3 {
    /** The usage of the uniform blocks' buffers: a uniform buffer written by mapping it. */
    private static final int UNIFORM_USAGE = GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE;

    /** The uniform blocks, each three deep so a frame never writes the buffer the one before still reads. */
    private final Map<Block, MappableRingBuffer> uniforms = new EnumMap<>(Block.class);
    //?} else {
    /*/^* The usage of the uniform blocks' buffers: a uniform buffer written by copying into it. ^/
    private static final int UNIFORM_USAGE = GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST;

    /^* The uniform blocks. Each is written in the command stream before the pass reads it, so one buffer is enough. ^/
    private final Map<Block, GpuBuffer> uniforms = new EnumMap<>(Block.class);
    *///?}
    //? if <26.2 {
    private final TimerWakeUp wakeUp = new TimerWakeUp();
    private final PassClock timer = new GlPassTimer(PassTimes.PASS, wakeUp);
    private final PassClock translucentTimer = new GlPassTimer(PassTimes.TRANSLUCENTS, wakeUp);
    private final PassClock hazeTimer = new GlPassTimer(PassTimes.HAZE, wakeUp);
    //?} else {
    /*private final PassClock timer = new TimestampPassTimer(PassTimes.PASS);
    private final PassClock translucentTimer = new TimestampPassTimer(PassTimes.TRANSLUCENTS);
    private final PassClock hazeTimer = new TimestampPassTimer(PassTimes.HAZE);
    /^* Whether a main target of another color format has been logged, which is done once. ^/
    private boolean warnedFormat;
    *///?}
    /** The usage of the buffers mods' quads are drawn from: vertices written by mapping. */
    private static final int QUADS_USAGE = GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_MAP_WRITE;
    /** The room for mods' quads at first, in bytes; made again twice as large as a frame holds more. */
    private static final int FIRST_QUADS_BYTES = 1 << 14;
    /** A quad's indices in the game's index buffer for quads: two triangles. */
    private static final int QUAD_INDICES = 6;
    /** A texel of white, opaque, in any byte order. */
    private static final int WHITE = 0xFFFFFFFF;
    /** The game's uniform block of the model-view matrix, as its shaders name it. */
    private static final String TRANSFORMS_UNIFORM = "DynamicTransforms";
    /** The name the game gives its OpenGL device from 26.2, which may be Vulkan's instead. */
    static final String OPEN_GL = "OpenGL";
    //? if <26.2 {
    /** What the half target is cleared to before each frame, as ARGB: no light, and a code of 0 for no pixel kept. */
    static final int NOTHING_KEPT = 0;
    //?} else {
    /*/^*
     * What the half target is cleared to before each frame: no light, and in alpha a code of 0 for no pixel kept, all
     * four given, as JOML's empty vector holds a w of 1.
     ^/
    static final Vector4fc NOTHING_KEPT = new Vector4f(0F, 0F, 0F, 0F);
    *///?}
    /** What the marks are cleared to before each frame at half: none, the shader's {@code LUMINEL_HALF_NO_MARK}. */
    static final double NOTHING_MARKED = 1.0;

    /** The camera the opaque particles drawn before the lights are drawn from, as its block is written. */
    private final ByteBuffer particleCameraBytes = ByteBuffer.allocateDirect(ShaderContract.PARTICLE_CAMERA_BYTES)
        .order(ByteOrder.nativeOrder());
    /** The camera that block was last written with. */
    private final WrittenBytes particleCameraWritten = new WrittenBytes();
    //? if <26.3 {
    /** The block of the camera the opaque particles are drawn from, three deep; null until first written. */
    private MappableRingBuffer particleCamera;
    //?}
    //? if >=26.3 {
    /*/^* The block of the camera the opaque particles are drawn from; null until first written. ^/
    private GpuBuffer particleCamera;
    *///?}
    /** Mods' quads, three deep as the uniform blocks are before 26.3; null until first drawn. */
    private MappableRingBuffer quadVertices;
    /** Mods' overlay quads, in a buffer of their own, as a buffer is written once a frame. */
    private MappableRingBuffer overlayVertices;
    /** The copy of the main color the passes read where they cannot read it in place. */
    private final ColorCopy sceneCopy = new ColorCopy("Luminel scene copy");
    //? if <26.1
    private final ColorCopy itemCopy = new ColorCopy("Luminel item copy");
    /** The main color as the first pass reads it this frame: the target's own view, or its copy's. */
    private GpuTextureView sceneView;
    /** The target a pass shading only some pixels keeps them in. */
    private final HalfLightTarget halfLight = new HalfLightTarget();
    private final MaskedPrograms<RenderPipeline> maskedPrograms = new MaskedPrograms<>(LatePipelines.PROGRAMS,
        LightPipelines::masked);
    /** That target in this frame's first pass at half the resolution; null in a frame at full. */
    private GpuTextureView halfView;
    /** The depth the pass putting the kept pixels together marks those it leaves to be shaded whole in. */
    private final HalfFillMarks fillMarks = new HalfFillMarks();
    /** Whether the device refused that target, so the first pass shades at full for the rest of the session. */
    private boolean halfRefused;
    /**
     * One white texel, which untextured quads sample and every sampler a pass declares unread is bound to, so none
     * points at a live target; null until made.
     */
    private Rgba8 whiteTexture;
    /** The GPU's facts ({@link DeviceFacts}), read as the first frame is readied; null until then. */
    private GpuFacts facts;
    /** The driver's texture barrier ({@link TextureBarrier}), looked up as the scene is first readied, or null. */
    private Runnable textureBarrier;
    private boolean barrierLookedUp;
    /** The copy of the target's depth the second pass reads, in the depth's own format; null until first taken. */
    private GpuTexture depthCopy;
    private GpuTextureView depthCopyView;
    /**
     * The main color as overlay quads draw into it against the depth's copy: a view of Luminel's own, closed with the
     * copy, as 1.21.11's views keep the framebuffer of each depth they were drawn against by its GL name, which a copy
     * made later may be given again; null while none is kept.
     */
    private GpuTextureView overlayColor;
    /** The lightmap the first-person hand is drawn by in a frame a light reaches round the camera; null till then. */
    private GpuTexture handLightmap;
    private GpuTextureView handLightmapView;
    /** What draws the lights' beams in the air. */
    private final HazeGpu haze = new HazeDraws(this, hazeTimer);
    /** Whether the copy holds a depth of the frame last lit, for its beams. */
    private boolean depthKept;
    /** Whether the copy holds the depth of the translucents' own target this frame, for the overlay quads. */
    private boolean translucentDepthKept;
    //? if <26.3 {
    /** The blocks whose buffers were drawn from since they were written, each to rotate before its next write. */
    private final Set<Block> drawnFrom = EnumSet.noneOf(Block.class);
    //?} else {
    /*/^* Whether the lights go on before the game's translucent geometry, not once its main pass has closed. ^/
    private static boolean beforeTranslucents;
    *///?}

    /** A texel of the renderer's textures, in bytes. */
    private static final int TEXEL_BYTES = 4;

    /** An RGBA8 texture with its view, and how the pass samples it. */
    private static final class Rgba8 implements Texture {
        private final GpuTexture texture;
        private final GpuTextureView view;
        private final FilterMode filter;
        /** Its mip levels; a sampler without mips holds every read to the first. */
        private final int levels;

        Rgba8(String label, int width, int height, boolean linear) {
            this(label, width, height, linear, 1);
        }

        Rgba8(String label, int width, int height, boolean linear, int levels) {
            GpuDevice device = RenderSystem.getDevice();
            //? if <26.2 {
            texture = device.createTexture(() -> label, SAMPLED_COPY_USAGE, TextureFormat.RGBA8, width, height, 1,
                levels);
            //?} else {
            /*texture = device.createTexture(() -> label, SAMPLED_COPY_USAGE, GpuFormat.RGBA8_UNORM, width, height,
                1, levels);
            *///?}
            view = device.createTextureView(texture);
            filter = linear ? FilterMode.LINEAR : FilterMode.NEAREST;
            this.levels = levels;
        }

        @Override
        public void write(int level, int x, int y, int width, int height, ByteBuffer texels) {
            writeTexels(texture, level, x, y, width, height, texels);
        }

        @Override
        public void close() {
            view.close();
            texture.close();
        }

        GpuSampler sampler() {
            return RenderSystem.getSamplerCache().getClampToEdge(filter, levels > 1);
        }
    }

    /**
     * Writes RGBA8 texels through a buffer the GPU copies from in order, so no pass in flight reading the texture is
     * waited for; before 26.2 a texture NeoForge's dev validation wraps is written from memory, as the game writes.
     */
    static void writeTexels(GpuTexture texture, int level, int x, int y, int width, int height, ByteBuffer texels) {
        //? if <26.2 {
        if (!(texture instanceof GlTexture held)) {
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, texels, NativeImage.Format.RGBA,
                level, 0, x, y, width, height);
            return;
        }
        GlStateManager._bindTexture(held.glId());
        GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, width);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, TEXEL_BYTES);
        PixelUploads.write(level, x, y, width, height, texels);
        //?} else {
        /*CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        GpuBufferSlice staged = encoder.transientMemory().uploadStaging(texels, TEXEL_BYTES, GpuBuffer.USAGE_COPY_SRC);
        encoder.copyBufferToTexture(staged, 0, 0, width, height, texture, x, y, width, height, level, 0);
        *///?}
    }

    /** A copy of a target's color for a pass to read, since a pass cannot read what it writes; null until taken. */
    static final class ColorCopy {
        private final String label;
        private GpuTexture texture;
        private GpuTextureView view;

        ColorCopy(String label) {
            this.label = label;
        }

        /** Copies the color in, remade at its size and in its format, and answers the copy. */
        GpuTextureView take(GpuTexture color) {
            GpuDevice device = RenderSystem.getDevice();
            int width = color.getWidth(0);
            int height = color.getHeight(0);
            if (texture == null || texture.getWidth(0) != width || texture.getHeight(0) != height) {
                close();
                texture = device.createTexture(() -> label, SAMPLED_COPY_USAGE, color.getFormat(), width, height, 1,
                    1);
                view = device.createTextureView(texture);
            }
            device.createCommandEncoder().copyTextureToTexture(color, texture, 0, 0, 0, 0, 0, width, height);
            return view;
        }

        void close() {
            if (view != null) {
                view.close();
                view = null;
            }
            if (texture != null) {
                texture.close();
                texture = null;
            }
        }
    }

    /** Load the translucent reach check and the empty moved-block iterator without loading every fastutil iterator. */
    static void loadDrawClasses() {
        TranslucentDraws.class.getName();
        LongIterators.class.getName();
        LongIterators.EmptyIterator.class.getName();
    }

    @Override
    public boolean shipShadows() {
        return false;
    }

    @Override
    public HazeGpu haze() {
        return haze;
    }

    /** From 26.2 the game draws depth reversed, near at 1. */
    @Override
    public float farDepth() {
        //? if <26.2 {
        return 1F;
        //?} else
        /*return 0F;*/
    }

    @Override
    public GpuFacts facts() {
        return facts;
    }

    /** As the loader's mixin hands it over ({@link LevelProjection}), the game keeping it on the GPU alone. */
    @Override
    public Matrix4fc levelProjection() {
        return LevelProjection.current();
    }

    /** OpenGL's depth runs -1..1 before 26.2; from 26.2 the device says, as Vulkan's runs zero to one. */
    @Override
    public boolean depthZeroToOne() {
        //? if <26.2 {
        return false;
        //?} else
        /*return RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();*/
    }

    /** From 26.2 the target's color must be in the pipelines' format, as the game refuses a pipeline that differs. */
    @Override
    public boolean ready(Frame frame) {
        RenderTarget target = frame.target();
        if (target.getColorTextureView() == null || target.getDepthTextureView() == null
            || RenderSystem.getProjectionMatrixBuffer() == null || RenderSystem.getShaderFog() == null) {
            return false;
        }
        if (facts == null) {
            facts = DeviceFacts.read(target);
        }
        //? if >=26.2 {
        /*if (target.getColorTexture().getFormat() != LightPipelines.TARGET_FORMAT) {
            warnOfFormat(target);
            return false;
        }
        *///?}
        return true;
    }
    //? if >=26.2 {
    /*

    private void warnOfFormat(RenderTarget target) {
        if (!warnedFormat) {
            warnedFormat = true;
            Luminel.LOGGER.warn("The main target's color is {}, not {}; the lights are not drawn",
                target.getColorTexture().getFormat(), LightPipelines.TARGET_FORMAT);
        }
    }
    *///?}

    @Override
    public Texture texture(String label, int width, int height, boolean linear) {
        return new Rgba8(label, width, height, linear);
    }

    @Override
    public MaskedPrograms<?> maskedPrograms() {
        return maskedPrograms;
    }

    @Override
    public Texture mippedTexture(String label, int width, int height, int levels) {
        return new Rgba8(label, width, height, true, levels);
    }

    /** On 26.3 only the bytes written are copied in; the shaders read no further. */
    @Override
    public void write(Block block, ByteBuffer written) {
        //? if <26.3 {
        MappableRingBuffer ring = uniforms.computeIfAbsent(block, DepthLightRenderer::buffer);
        if (drawnFrom.remove(block)) {
            ring.rotate();
        }
        //?}
        //? if <26.2 {
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        try (GpuBuffer.MappedView view = encoder.mapBuffer(ring.currentBuffer(), false, true)) {
            view.data().put(written);
        }
        //?}
        //? if >=26.2 && <26.3 {
        /*try (GpuBufferSlice.MappedView view = ring.currentBuffer().map(false, true)) {
            view.data().put(written);
        }
        *///?}
        //? if >=26.3 {
        /*GpuBuffer buffer = uniforms.computeIfAbsent(block, DepthLightRenderer::buffer);
        RenderSystem.getDevice().createCommandEncoder().writeToBuffer(buffer.slice(0, written.remaining()), written);
        *///?}
    }

    //? if <26.3 {
    private static MappableRingBuffer buffer(Block block) {
        return new MappableRingBuffer(() -> "Luminel " + block.shaderName(), UNIFORM_USAGE, block.bytes());
    }
    //?} else {
    /*private static GpuBuffer buffer(Block block) {
        return RenderSystem.getDevice().createBuffer(() -> "Luminel " + block.shaderName(), UNIFORM_USAGE,
            block.bytes());
    }
    *///?}

    /** Read in place only where the game and driver both allow it. Otherwise take a copy before opening the pass. */
    @Override
    public void readyScene(Frame frame) {
        depthKept = false;
        LatePipelines.PROGRAMS.frame();
        dropStaleOverlayColor(frame.target());
        if (textureBarrier() != null) {
            sceneCopy.close();
            sceneView = frame.target().getColorTextureView();
            return;
        }
        sceneView = sceneCopy.take(frame.target().getColorTexture());
    }

    /** The picture as drawn by now, copied over the scene's copy, done with by then, or apart where none is kept. */
    GpuTextureView copied(Frame frame, ColorCopy apart) {
        return (textureBarrier() == null ? sceneCopy : apart).take(frame.target().getColorTexture());
    }

    /**
     * Look up the barrier once. Only OpenGL can issue one between draws, and only before 26.4 can the pass
     * sample its own color attachment. A null barrier selects the scene copy.
     */
    private Runnable textureBarrier() {
        if (!barrierLookedUp) {
            barrierLookedUp = true;
            //? if <26.2 {
            textureBarrier = TextureBarrier.find();
            //?} else {
            /*String backend = RenderSystem.getDevice().getDeviceInfo().backendName();
            textureBarrier = OPEN_GL.equals(backend) ? TextureBarrier.find() : TextureBarrier.none(backend);
            *///?}
        }
        return textureBarrier;
    }

    /** Has what was drawn so far seen by the first pass, where it reads the main color in place. */
    private void barrierIfInPlace() {
        if (textureBarrier != null) {
            textureBarrier.run();
        }
    }

    /** With Fabulous graphics, or 26.3's improved transparency. */
    @Override
    public boolean shaderTransparency() {
        //? if <26.2
        return Minecraft.useShaderTransparency();
        //? if >=26.2 && <26.3
        /*return Minecraft.getInstance().gameRenderer.gameRenderState().useShaderTransparency();*/
        //? if >=26.3
        /*return Minecraft.getInstance().gameRenderer.useImprovedTransparency();*/
    }

    /** On 26.3 once the lights go on before the main pass's translucent terrain, which {@code SolidPass} notes. */
    @Override
    public boolean translucentsFollow() {
        //? if <26.3
        return true;
        //? if >=26.3
        /*return beforeTranslucents;*/
    }
    //? if >=26.3 {
    /*

    /^* Notes that the game hands over the moment before its translucent terrain, where the lights go on from then. ^/
    public static void drawnBeforeTranslucents() {
        beforeTranslucents = true;
    }
    *///?}

    @Override
    public boolean translucentsComposited() {
        //? if <26.3
        return shaderTransparency();
        //? if >=26.3
        /*return false;*/
    }

    /**
     * The target the game draws translucent terrain into with Fabulous graphics, its depth begun as a copy of the
     * main target's; null where that terrain goes into the main target, as always on 26.3.
     */
    private static RenderTarget translucentTarget() {
        //? if <26.2
        return Minecraft.getInstance().levelRenderer.getTranslucentTarget();
        //? if >=26.2 && <26.3
        /*return Minecraft.getInstance().levelRenderer.translucentTarget();*/
        //? if >=26.3
        /*return null;*/
    }

    @Override
    public boolean copiesDepthBeforeTranslucents() {
        return false;
    }

    /**
     * From what the game draws between the first pass and the second ({@link TranslucentDraws}); always under 26.3's
     * improved transparency, whose passes draw rain, clouds and the world border with the translucents.
     */
    @Override
    public boolean translucentsNear(Reaches reaches) {
        //? if >=26.3 {
        /*if (shaderTransparency()) {
            return true;
        }
        *///?}
        return TranslucentDraws.near(reaches);
    }

    @Override
    public boolean translucentTerrainInView() {
        return TranslucentDraws.terrainInView();
    }

    /**
     * The copy is remade at the target's size and in its depth's format. None is taken where translucents have a
     * target of their own, as the main target's depth then stays as the first pass found it.
     */
    @Override
    public void copyDepth(Frame frame) {
        //? if <26.3 {
        if (shaderTransparency()) {
            return;
        }
        //?}
        translucentDepthKept = false;
        copyDepth(frame.target().getDepthTexture());
    }

    /**
     * Their own target is the game's only while the level is drawn, so its depth, which holds the main target's and
     * theirs, is copied for the overlay quads drawn after.
     */
    @Override
    public void keepTranslucentDepth(Frame frame) {
        dropStaleOverlayColor(frame.target());
        RenderTarget own = translucentsComposited() ? translucentTarget() : null;
        if (own != null && drawnInto(own) && sameSize(own, frame.target())) {
            copyDepth(own.getDepthTexture());
            translucentDepthKept = true;
        }
    }

    private void copyDepth(GpuTexture depth) {
        depthKept = true;
        GpuDevice device = RenderSystem.getDevice();
        int width = depth.getWidth(0);
        int height = depth.getHeight(0);
        if (depthCopy == null || depthCopy.getWidth(0) != width || depthCopy.getHeight(0) != height
            || depthCopy.getFormat() != depth.getFormat()) {
            closeDepthCopy();
            depthCopy = device.createTexture(() -> "Luminel depth copy", DEPTH_COPY_USAGE, depth.getFormat(), width,
                height, 1, 1);
            depthCopyView = device.createTextureView(depthCopy);
        }
        device.createCommandEncoder().copyTextureToTexture(depth, depthCopy, 0, 0, 0, 0, 0, width, height);
    }

    /**
     * At only some pixels where the pass asks: every spacing-th of every spacing-th row kept in the half target, which
     * reads the scene and writes none of it, then put together into the target's color, the one draw writing it.
     */
    @Override
    public Drawn draw(Frame frame, Pass pass) {
        barrierIfInPlace();
        halfView = null;
        if (pass.half() && !halfRefused) {
            drawAtHalf(frame, pass);
        }
        if (halfView == null && !drawFirstPass(frame, pass)) {
            return null;
        }
        //? if <26.1
        drawItems(frame, pass);
        return new Drawn(halfView != null, pass.split());
    }

    /**
     * The first pass at half the resolution, unless the device refuses the half target, as one wrapping the game's to
     * check or change its calls may refuse a texture it did not make: then said once in the log, and never tried again.
     */
    private void drawAtHalf(Frame frame, Pass pass) {
        try {
            halfView = halfLight.view(frame.target(), pass.spacing());
            if (!drawFirstPass(frame, pass)) {
                halfView = null;
            }
        } catch (RuntimeException refused) {
            halfView = null;
            halfRefused = true;
            halfLight.close();
            fillMarks.close();
            Luminel.LOGGER.warn("The device refused the target of the lights at half the resolution, so they are"
                + " shaded at full from now on: {}", refused.toString());
        }
    }

    /**
     * Draws the first pass, the scene's one reader, by its pipelines in order: at half the resolution the pixels left
     * to be shaded whole are filled in behind a barrier of their own where the scene is read in place, as the pass
     * putting the kept pixels together has written it.
     */
    private boolean drawFirstPass(Frame frame, Pass pass) {
        List<RenderPipeline> pipelines = firstPass(pass);
        //? if >=26.3 {
        /*if (!LoadedPipelines.hasAll(pipelines)) {
            return false;
        }
        *///?}
        for (RenderPipeline pipeline : pipelines) {
            if (LightPipelines.fillsHalf(pipeline)) {
                barrierIfInPlace();
            }
            draw(frame.target(), pass, pipeline, null, sceneView);
        }
        return true;
    }

    @Override
    public boolean halfRefused() {
        return halfRefused;
    }

    /**
     * The first pass's pipelines in the order drawn, by its shader: the one, or the two of a frame split by distance;
     * at only some pixels those keeping them, then the one putting them together and the one shading
     * whole the pixels that leaves.
     */
    private List<RenderPipeline> firstPass(Pass pass) {
        boolean half = halfView != null;
        List<RenderPipeline> pipelines = new ArrayList<>();
        List<RenderPipeline> masked = masked(pass);
        if (masked != null) {
            pipelines.add(masked.get(0));
        } else if (pass.split()) {
            pipelines.addAll(LightPipelines.split(pass.shading(), pass.reads(), half));
        } else {
            pipelines.add(half ? LightPipelines.half(pass.shading(), pass.reads(), DepthGpu.HalfStep.KEEP)
                : LightPipelines.firstPass(pass.shading(), pass.reads()));
        }
        if (half) {
            pipelines.add(LightPipelines.half(pass.shading(), pass.reads(), pass.composite()));
            pipelines.add(masked != null ? masked.get(1)
                : LightPipelines.half(pass.shading(), pass.reads(), DepthGpu.HalfStep.FILL));
        }
        return pipelines;
    }

    /**
     * The pipelines drawing a pass's lights through their masks, or null for a pass drawn by the others, as in the one
     * frame the device refuses the half target: those for every pixel may not be compiled then.
     */
    private List<RenderPipeline> masked(Pass pass) {
        return pass.masked() == null || pass.masked().half() != (halfView != null) ? null
            : LightPipelines.masked(pass.masked());
    }
    //? if <26.1 {

    /**
     * With Fabulous graphics 1.21.11 draws the items in the level into a target of their own, its depth begun as the
     * opaque terrain's: the quad is drawn again into it, read from a copy of its color, so the items take the lights
     * as the main target's surfaces do.
     */
    private void drawItems(Frame frame, Pass pass) {
        RenderTarget items = shaderTransparency() ? Minecraft.getInstance().levelRenderer.getItemEntityTarget() : null;
        RenderPipeline pipeline = LightPipelines.items(pass.shading(), pass.reads());
        if (items != null && drawnInto(items) && sameSize(items, frame.target())
            && LatePipelines.PROGRAMS.ready(List.of(pipeline))) {
            draw(items, pass, pipeline, null, itemCopy.take(items.getColorTexture()));
        }
    }
    //?}

    /**
     * Into the translucents' own target where they have one, told from the main target's depth behind them; the pass
     * names no scene, so none is handed it.
     */
    @Override
    public Resolution drawTranslucents(Frame frame, Pass pass) {
        RenderTarget own = translucentTarget();
        if (own == null) {
            return drawTranslucents(frame.target(), pass, depthCopyView);
        }
        return drawnInto(own) ? drawTranslucents(own, pass, frame.target().getDepthTextureView()) : Resolution.NONE;
    }

    /**
     * The second pass into a target's color by its pipelines in order, at half the resolution where the pass asks and
     * the device and pipelines allow it. The one putting the kept pixels together reads what the other wrote alone,
     * so no barrier parts them.
     */
    private Resolution drawTranslucents(RenderTarget target, Pass pass, GpuTextureView depthBefore) {
        halfView = pass.half() && !halfRefused ? halfLight.view(target, pass.spacing()) : null;
        List<RenderPipeline> masked = masked(pass);
        //? if >=26.3 {
        /*List<RenderPipeline> pipelines = masked != null ? masked
            : LoadedPipelines.translucents(pass.reads(), halfView != null);
        if (pipelines.isEmpty()) {
            halfView = null;
            return Resolution.NONE;
        }
        if (!LightPipelines.keepsHalf(pipelines.getFirst())) {
            halfView = null;
        }
        *///?} else {
        List<RenderPipeline> pipelines = masked != null ? masked : halfView == null
            ? List.of(LightPipelines.translucents(pass.reads())) : LightPipelines.translucentHalf(pass.reads());
        //?}
        for (RenderPipeline pipeline : pipelines) {
            draw(target, pass, pipeline, depthBefore, null);
        }
        return halfView != null ? Resolution.HALF : Resolution.FULL;
    }

    /** Whether the pipelines can draw into a target of the game's: it has its textures, in the main target's format. */
    private static boolean drawnInto(RenderTarget target) {
        //? if <26.2 {
        return target.getColorTextureView() != null && target.getDepthTextureView() != null;
        //?} else {
        /*return target.getColorTextureView() != null && target.getDepthTextureView() != null
            && target.getColorTexture().getFormat() == LightPipelines.TARGET_FORMAT;
        *///?}
    }

    /**
     * Draws the quad into a target's color by a pipeline of the light shader's, which reads that target's depth, the
     * copy of its color and, if given it, the depth as it was before the translucents.
     */
    private void draw(RenderTarget target, Pass pass, RenderPipeline pipeline, GpuTextureView depthBefore,
        GpuTextureView scene) {
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        readyUnread(pipeline);
        try (RenderPass drawn = lightsPass(encoder, target, pipeline)) {
            setPipeline(drawn, pipeline);
            drawn.setUniform(LightPipelines.PROJECTION_UNIFORM, RenderSystem.getProjectionMatrixBuffer());
            drawn.setUniform(LightPipelines.FOG_UNIFORM, RenderSystem.getShaderFog());
            bindBlocks(drawn, Block.WITHOUT_SHIPS);
            bind(drawn, pipeline, ShaderContract.DEPTH_SAMPLER, target.getDepthTextureView(), nearest);
            bind(drawn, pipeline, ShaderContract.VOLUME_SAMPLER, pass.volumes());
            bind(drawn, pipeline, ShaderContract.TILE_SAMPLER, pass.tiles());
            bind(drawn, pipeline, ShaderContract.MASK_SAMPLER, pass.masks());
            bind(drawn, pipeline, ShaderContract.DEPTH_BEFORE_SAMPLER, depthBefore, nearest);
            bind(drawn, pipeline, ShaderContract.HALF_LIGHT_SAMPLER, halfView, nearest);
            bindSurface(drawn, pipeline, pass, nearest, scene);
            bindUnread(drawn, pipeline);
            drawQuads(drawn, 0, 1);
        }
    }

    /**
     * The render pass a pipeline of the light shader's draws in: one keeping pixels at half the resolution into the
     * half target, which the one putting them together reads, cleared first unless it draws a frame split by distance
     * past the marks, where its marks lie beside it; that one, which clears the marks, and those filling in the pixels
     * it marks against the marks, through their own view of the target's color, as does a frame split by distance at
     * full; any other into the target's color. Marks drawn into are cleared first.
     */
    private RenderPass lightsPass(CommandEncoder encoder, RenderTarget target, RenderPipeline pipeline) {
        boolean marked = LightPipelines.drawsAgainstMarks(pipeline);
        OptionalDouble marksCleared = LightPipelines.writesMarks(pipeline) ? OptionalDouble.of(NOTHING_MARKED)
            : OptionalDouble.empty();
        boolean keptCleared = !marked || LightPipelines.writesMarks(pipeline);
        //? if <26.2 {
        OptionalInt cleared = keptCleared ? OptionalInt.of(NOTHING_KEPT) : OptionalInt.empty();
        if (LightPipelines.keepsHalf(pipeline)) {
            return marked ? encoder.createRenderPass(() -> "Luminel depth lights", halfView, cleared,
                halfLight.marks(target), marksCleared)
                : encoder.createRenderPass(() -> "Luminel depth lights", halfView, cleared);
        }
        if (marked) {
            return encoder.createRenderPass(() -> "Luminel depth lights", fillMarks.color(target),
                OptionalInt.empty(), fillMarks.marks(target), marksCleared);
        }
        return encoder.createRenderPass(() -> "Luminel depth lights", target.getColorTextureView(),
            OptionalInt.empty());
        //?} else if >=26.4 {
        /*var layout = PipelineLayouts.layout(pipeline);
        boolean half = LightPipelines.keepsHalf(pipeline);
        var color = half ? halfView : marked ? fillMarks.color(target) : target.getColorTextureView();
        Optional<Vector4fc> cleared = half && keptCleared ? Optional.of(NOTHING_KEPT) : Optional.empty();
        return marked ? encoder.createRenderPass(() -> "Luminel depth lights", layout, color, cleared,
            half ? halfLight.marks(target) : fillMarks.marks(target), marksCleared)
            : encoder.createRenderPass(() -> "Luminel depth lights", layout, color, cleared);
        *///?} else {
        /*Optional<Vector4fc> cleared = keptCleared ? Optional.of(NOTHING_KEPT) : Optional.empty();
        if (LightPipelines.keepsHalf(pipeline)) {
            return marked ? encoder.createRenderPass(() -> "Luminel depth lights", halfView, cleared,
                halfLight.marks(target), marksCleared)
                : encoder.createRenderPass(() -> "Luminel depth lights", halfView, cleared);
        }
        if (marked) {
            return encoder.createRenderPass(() -> "Luminel depth lights", fillMarks.color(target), Optional.empty(),
                fillMarks.marks(target), marksCleared);
        }
        return encoder.createRenderPass(() -> "Luminel depth lights", target.getColorTextureView(), Optional.empty());
        *///?}
    }

    /**
     * Binds what the first pass reads a surface's color by, of what the pipeline names: the scene's copy, the game's
     * lightmaps and light, without the blocks lights stand in for too, and the surface grid.
     */
    private void bindSurface(RenderPass drawn, RenderPipeline pipeline, Pass pass, GpuSampler nearest,
        GpuTextureView scene) {
        GpuSampler linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        GpuTextureView lightmap = lightmap();
        bind(drawn, pipeline, ShaderContract.SCENE_SAMPLER, scene, nearest);
        bind(drawn, pipeline, ShaderContract.LIGHTMAP_SAMPLER, lightmap, linear);
        bind(drawn, pipeline, ShaderContract.STEADY_LIGHTMAP_SAMPLER, SteadyLightmap.lightmap(lightmap), linear);
        bind(drawn, pipeline, ShaderContract.GAME_LIGHT_SAMPLER, pass.gameLight());
        bind(drawn, pipeline, ShaderContract.SURFACE_SAMPLER, pass.surfaces());
        bind(drawn, pipeline, ShaderContract.SURFACE_PALETTE_SAMPLER, pass.palette());
        bind(drawn, pipeline, ShaderContract.GAME_LIGHT_WITHOUT_SAMPLER, pass.gameLightWithout());
    }

    /** Makes the white texel unread samplers are bound to, before the pass opens, where the pipeline declares any. */
    void readyUnread(RenderPipeline pipeline) {
        if (!LightPipelines.unread(pipeline).isEmpty()) {
            whiteTexel();
        }
    }

    /** Binds the white texel to each sampler the pipeline declares unread. */
    void bindUnread(RenderPass drawn, RenderPipeline pipeline) {
        for (String sampler : LightPipelines.unread(pipeline)) {
            bindTexture(drawn, sampler, whiteTexture.view, whiteTexture.sampler());
        }
    }

    /** Particles read the blocks as last written and the pass's textures, bound where the game draws them. */
    @Override
    public void lightParticles(Pass pass) {
        ParticleLights.light(pass == null ? null : (drawn, pipeline) -> bindParticles(drawn, pipeline, pass));
    }

    private void bindParticles(RenderPass drawn, RenderPipeline pipeline, Pass pass) {
        bindLights(drawn, pipeline, pass);
        //? if <26.3 {
        if (particleCamera != null) {
            drawn.setUniform(ShaderContract.PARTICLE_CAMERA_BLOCK, particleCamera.currentBuffer());
        }
        //?}
        //? if >=26.3 {
        /*if (particleCamera != null) {
            drawn.setUniform(ShaderContract.PARTICLE_CAMERA_BLOCK, particleCamera);
        }
        *///?}
    }

    @Override
    public int particleBatchesSwapped() {
        return ParticleLights.takeSwapped();
    }

    @Override
    public boolean markedParticlesDrawn() {
        return ParticleLights.takeMarked();
    }

    @Override
    public int handLightmapSwaps() {
        return HandLight.takeSwapped();
    }

    /** Binds blocks as last written; before 26.3 they count as drawn from, so their next write rotates past them. */
    void bindBlocks(RenderPass drawn, List<Block> blocks) {
        for (Block block : blocks) {
            //? if <26.3 {
            drawn.setUniform(block.shaderName(), uniforms.get(block).currentBuffer());
            //?} else
            /*drawn.setUniform(block.shaderName(), uniforms.get(block));*/
        }
        //? if <26.3
        drawnFrom.addAll(blocks);
    }

    /**
     * Binds the lights' blocks as last written, the pass's textures and the steady lightmap a pipeline adding the
     * lights names.
     */
    private void bindLights(RenderPass drawn, RenderPipeline pipeline, Pass pass) {
        bindBlocks(drawn, Block.LIT_POINTS);
        for (String sampler : ShaderContract.particleSamplers()) {
            bind(drawn, pipeline, sampler, pass.particleTexture(sampler));
        }
        bind(drawn, pipeline, ShaderContract.STEADY_LIGHTMAP_SAMPLER, SteadyLightmap.lightmap(lightmap()),
            RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
    }

    /**
     * The depth of the frame once the level is drawn, or as it was {@code before} its water and glass; both the main
     * target's where the copy holds none. With Fabulous graphics the copy is the one with them.
     */
    GpuTextureView beamDepth(Frame frame, boolean before) {
        return depthKept && translucentsComposited() != before ? depthCopyView : frame.target().getDepthTextureView();
    }

    /** The hand's lightmap is drawn now, from the game's and the blocks as last written, a triangle over it all. */
    @Override
    public boolean lightHand(Pass pass) {
        if (pass == null
            //? if >=26.3
            /*|| !LoadedPipelines.has(LightPipelines.handLight())*/
        ) {
            HandLight.light(null);
            return false;
        }
        GpuDevice device = RenderSystem.getDevice();
        if (handLightmap == null) {
            //? if <26.2 {
            handLightmap = device.createTexture(() -> "Luminel hand lightmap", DRAWN_INTO_USAGE, TextureFormat.RGBA8,
                GameLight.LEVELS, GameLight.LEVELS, 1, 1);
            //?} else {
            /*handLightmap = device.createTexture(() -> "Luminel hand lightmap", DRAWN_INTO_USAGE,
                GpuFormat.RGBA8_UNORM, GameLight.LEVELS, GameLight.LEVELS, 1, 1);
            *///?}
            handLightmapView = device.createTextureView(handLightmap);
        }
        readyUnread(LightPipelines.handLight());
        RenderPipeline hand = LightPipelines.handLight();
        try (RenderPass drawn = passInto("Luminel hand light", hand, handLightmapView, false)) {
            setPipeline(drawn, hand);
            bindLights(drawn, hand, pass);
            bind(drawn, hand, ShaderContract.LIGHTMAP_SAMPLER, lightmap(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            bindUnread(drawn, hand);
            //? if <26.2 {
            drawn.draw(0, TRIANGLE_VERTICES);
            //?} else
            /*drawn.draw(TRIANGLE_VERTICES, 1, 0, 0);*/
        }
        HandLight.light(handLightmapView);
        return true;
    }

    /**
     * Written for the opaque particles drawn before the lights' pass, which then take the frame before's lights; not
     * again while the camera holds still.
     */
    @Override
    public void particlesSeenFrom(double x, double y, double z) {
        ParticleLights.beforeLights();
        ByteBuffer camera = particleCameraBytes.clear().putFloat((float) x).putFloat((float) y).putFloat((float) z)
            .putFloat(0F).flip();
        if (!particleCameraWritten.changes(camera)) {
            return;
        }
        //? if <26.3 {
        if (particleCamera == null) {
            particleCamera = new MappableRingBuffer(() -> "Luminel particle camera", UNIFORM_USAGE,
                ShaderContract.PARTICLE_CAMERA_BYTES);
        }
        particleCamera.rotate();
        //?}
        //? if <26.2 {
        try (GpuBuffer.MappedView view = RenderSystem.getDevice().createCommandEncoder()
            .mapBuffer(particleCamera.currentBuffer(), false, true)) {
            view.data().put(camera);
        }
        //?}
        //? if >=26.2 && <26.3 {
        /*try (GpuBufferSlice.MappedView view = particleCamera.currentBuffer().map(false, true)) {
            view.data().put(camera);
        }
        *///?}
        //? if >=26.3 {
        /*if (particleCamera == null) {
            particleCamera = RenderSystem.getDevice().createBuffer(() -> "Luminel particle camera", UNIFORM_USAGE,
                ShaderContract.PARTICLE_CAMERA_BYTES);
        }
        RenderSystem.getDevice().createCommandEncoder().writeToBuffer(particleCamera.slice(), camera);
        *///?}
    }

    /**
     * Drawn in a pass of their own onto the target's color against its depth, through the game's projection, fog
     * and its block for the model-view matrix, as the game draws its own colored quads; run by run, each sampling its
     * texture, or one white texel where untextured, the shader filtering it. Overlay quads go against the depth kept
     * of the translucents' own target where they have one.
     */
    @Override
    public void drawQuads(Frame frame, ByteBuffer corners, List<QuadRun> runs, boolean fogged, boolean overlay) {
        //? if >=26.3 {
        /*if (!LoadedPipelines.has(LightPipelines.quads(fogged))) {
            return;
        }
        *///?}
        int indexCount = corners.remaining() / QuadOrder.QUAD_BYTES * QUAD_INDICES;
        MappableRingBuffer ring = quadVertices(overlay ? overlayVertices : quadVertices, corners);
        if (overlay) {
            overlayVertices = ring;
        } else {
            quadVertices = ring;
        }
        GpuBuffer vertices = written(ring, corners);
        GpuTextureView depth = overlay && translucentDepthKept ? depthCopyView : frame.target().getDepthTextureView();
        if (overlay) {
            translucentDepthKept = false;
        }
        //? if <26.2 {
        GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(frame.modelView(),
            new Vector4f(1F, 1F, 1F, 1F), new Vector3f(), new Matrix4f());
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
        //?} else {
        /*GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f(frame.modelView()));
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        *///?}
        GpuBuffer indexBuffer = indices.getBuffer(indexCount);
        GpuTextureView color = depth == depthCopyView ? overlayColor(frame.target())
            : frame.target().getColorTextureView();
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        GpuTextureView white = whiteTexel();
        try (RenderPass drawn = quadsPass(color, depth)) {
            setPipeline(drawn, LightPipelines.quads(fogged));
            RenderSystem.bindDefaultUniforms(drawn);
            drawn.setUniform(TRANSFORMS_UNIFORM, transforms);
            drawn.setIndexBuffer(indexBuffer, indices.type());
            //? if <26.2 {
            drawn.setVertexBuffer(0, vertices);
            //?} else
            /*drawn.setVertexBuffer(0, vertices.slice());*/
            for (QuadRun run : runs) {
                drawRun(drawn, run, white, sampler);
            }
        }
        ring.rotate();
    }

    /**
     * Draws a run of quads from the buffer bound, sampling its texture, or the white texel where untextured; none for a
     * texture the game has not made yet, has closed, or made not to be sampled.
     */
    private static void drawRun(RenderPass drawn, QuadRun run, GpuTextureView white, GpuSampler sampler) {
        GpuTextureView texture = run.texture() == null ? white : sampledView(run.texture());
        if (texture == null) {
            return;
        }
        bindTexture(drawn, LightPipelines.QUADS_SAMPLER, texture, sampler);
        //? if <26.2 {
        drawn.drawIndexed(run.first() * QuadOrder.QUAD_CORNERS, 0, run.quads() * QUAD_INDICES, 1);
        //?} else
        /*drawn.drawIndexed(run.quads() * QUAD_INDICES, 1, 0, run.first() * QuadOrder.QUAD_CORNERS, 0);*/
    }

    /** A texture's view, or null while the game has not made it, once it has closed it, or where it can't be read. */
    private static GpuTextureView sampledView(AbstractTexture texture) {
        GpuTextureView view;
        try {
            //? if >=26.4 {
            /*view = texture.textureView();
            *///?} else
            view = texture.getTextureView();
        } catch (IllegalStateException notMade) {
            return null;
        }
        boolean sampled = !view.isClosed() && (view.texture().usage() & GpuTexture.USAGE_TEXTURE_BINDING) != 0;
        return sampled ? view : null;
    }

    /** The masks' texture, or a white texel until the first image is up; asked outside any pass. */
    Texture masks(Pass pass) {
        if (pass.masks() == null) {
            whiteTexel();
            return whiteTexture;
        }
        return pass.masks();
    }

    /** The white texel, made as first asked, outside any pass, as writing a texture must be. */
    private GpuTextureView whiteTexel() {
        if (whiteTexture == null) {
            whiteTexture = new Rgba8("Luminel white texel", 1, 1, false);
            whiteTexture.write(0, 0, 1, 1, ByteBuffer.allocateDirect(Integer.BYTES).putInt(0, WHITE));
        }
        return whiteTexture.view;
    }

    private static boolean sameSize(RenderTarget one, RenderTarget other) {
        GpuTexture depth = one.getDepthTexture();
        GpuTexture color = other.getColorTexture();
        return depth.getWidth(0) == color.getWidth(0) && depth.getHeight(0) == color.getHeight(0);
    }

    /** A pass onto the target's color against a depth of its size, clearing neither. */
    private static RenderPass quadsPass(GpuTextureView color, GpuTextureView depth) {
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        //? if <26.2 {
        return encoder.createRenderPass(() -> "Luminel lit quads", color, OptionalInt.empty(), depth,
            OptionalDouble.empty());
        //?} else if >=26.4 {
        /*return encoder.createRenderPass(() -> "Luminel lit quads",
            net.minecraft.client.renderer.RenderPassLayouts.COLOR_DEPTH, color, Optional.empty(), depth,
            OptionalDouble.empty());
        *///?} else {
        /*return encoder.createRenderPass(() -> "Luminel lit quads", color, Optional.empty(), depth,
            OptionalDouble.empty());
        *///?}
    }

    /** A buffer with room for the quads' corners: that one, or one made in its place larger if they outgrow it. */
    private static MappableRingBuffer quadVertices(MappableRingBuffer ring, ByteBuffer corners) {
        if (ring != null && ring.size() >= corners.remaining()) {
            return ring;
        }
        int room = ring == null ? FIRST_QUADS_BYTES : ring.size();
        if (ring != null) {
            ring.close();
        }
        return new MappableRingBuffer(() -> "Luminel lit quads", QUADS_USAGE,
            Math.max(room, Integer.highestOneBit(corners.remaining() - 1) * 2));
    }

    /** Writes the quads' corners into the buffer this frame draws from. */
    private static GpuBuffer written(MappableRingBuffer ring, ByteBuffer corners) {
        GpuBuffer vertices = ring.currentBuffer();
        //? if <26.2 {
        try (GpuBuffer.MappedView view = RenderSystem.getDevice().createCommandEncoder().mapBuffer(vertices, false,
            true)) {
            view.data().put(corners);
        }
        //?} else {
        /*try (GpuBufferSlice.MappedView view = vertices.map(false, true)) {
            view.data().put(corners);
        }
        *///?}
        return vertices;
    }

    private void closeQuads() {
        if (quadVertices != null) {
            quadVertices.close();
            quadVertices = null;
        }
        if (overlayVertices != null) {
            overlayVertices.close();
            overlayVertices = null;
        }
    }

    /** The pass a pipeline draws in, into a view alone, cleared to 0 first or drawn over as it is. */
    static RenderPass passInto(String label, RenderPipeline pipeline, GpuTextureView into, boolean cleared) {
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        //? if <26.2 {
        return encoder.createRenderPass(() -> label, into, cleared ? OptionalInt.of(NOTHING_KEPT)
            : OptionalInt.empty());
        //?} else if >=26.4 {
        /*return encoder.createRenderPass(() -> label, PipelineLayouts.layout(pipeline), into,
            cleared ? Optional.of(NOTHING_KEPT) : Optional.empty());
        *///?} else {
        /*return encoder.createRenderPass(() -> label, into, cleared ? Optional.of(NOTHING_KEPT) : Optional.empty());
        *///?}
    }

    /** 26.3 takes the compiled pipeline from the game's cache. */
    static void setPipeline(RenderPass drawn, RenderPipeline pipeline) {
        //? if <26.3 {
        drawn.setPipeline(pipeline);
        //?} else if >=26.4 {
        /*drawn.setPipeline(RenderSystem.getCompiledPipeline(pipeline, drawn.activeSubpass()));
        *///?} else
        /*drawn.setPipeline(RenderSystem.getCompiledPipeline(pipeline));*/
    }

    /** Binds one of the pass's textures under a sampler's name, where the pipeline reads that sampler. */
    static void bind(RenderPass drawn, RenderPipeline pipeline, String sampler, Texture texture) {
        if (LightPipelines.samplers(pipeline).contains(sampler)) {
            Rgba8 bound = (Rgba8) LightPipelines.bound(pipeline, sampler, texture);
            bindTexture(drawn, sampler, bound.view, bound.sampler());
        }
    }

    /** Binds a texture under a sampler's name where the pipeline reads it. */
    static void bind(RenderPass drawn, RenderPipeline pipeline, String name, GpuTextureView view,
        GpuSampler sampler) {
        if (LightPipelines.samplers(pipeline).contains(name)) {
            bindTexture(drawn, name, LightPipelines.bound(pipeline, name, view),
                LightPipelines.bound(pipeline, name, sampler));
        }
    }

    /** Binds a texture under a sampler's name; 26.3 binds it as it does a uniform. */
    private static void bindTexture(RenderPass drawn, String name, GpuTextureView view, GpuSampler sampler) {
        //? if <26.3 {
        drawn.bindTexture(name, view, sampler);
        //?} else
        /*drawn.setUniform(name, view, sampler);*/
    }

    /**
     * Draws so many quads from the {@code first} on, six vertices each, placed by the shader; before 26.2 through the
     * game's sequential index buffer.
     */
    static void drawQuads(RenderPass pass, int first, int quads) {
        //? if <26.2 {
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.TRIANGLES);
        pass.setIndexBuffer(indices.getBuffer((first + quads) * QUAD_VERTICES), indices.type());
        pass.drawIndexed(0, first * QUAD_VERTICES, quads * QUAD_VERTICES, 1);
        //?} else
        /*pass.draw(quads * QUAD_VERTICES, 1, first * QUAD_VERTICES, 0);*/
    }

    /** The game's lightmap this frame, a texel per block and sky light level; 26.1 moved it to the game renderer. */
    private static GpuTextureView lightmap() {
        //? if <26.1 {
        return Minecraft.getInstance().gameRenderer.lightTexture().getTextureView();
        //?} else
        /*return Minecraft.getInstance().gameRenderer.levelLightmap();*/
    }

    @Override
    public PassClock clock() {
        return timer;
    }

    @Override
    public PassClock translucentClock() {
        return translucentTimer;
    }

    @Override
    public void release() {
        releaseCopies();
        closeQuads();
        closeHandLightmap();
        if (whiteTexture != null) {
            whiteTexture.close();
            whiteTexture = null;
        }
        if (particleCamera != null) {
            particleCamera.close();
            particleCamera = null;
            particleCameraWritten.forget();
        }
        //? if <26.3 {
        uniforms.values().forEach(MappableRingBuffer::close);
        //?} else
        /*uniforms.values().forEach(GpuBuffer::close);*/
        uniforms.clear();
        //? if <26.3
        drawnFrom.clear();
    }

    private void closeHandLightmap() {
        HandLight.light(null);
        if (handLightmap != null) {
            handLightmapView.close();
            handLightmap.close();
            handLightmap = null;
            handLightmapView = null;
        }
    }

    @Override
    public void releaseCopies() {
        sceneCopy.close();
        sceneView = null;
        halfLight.close();
        halfView = null;
        fillMarks.close();
        //? if <26.1
        itemCopy.close();
        closeDepthCopy();
    }

    /** The view of the main color overlay quads draw into against the depth's copy, made again for a new target. */
    private GpuTextureView overlayColor(RenderTarget target) {
        if (overlayColor == null || overlayColor.texture() != target.getColorTexture()) {
            closeOverlayColor();
            overlayColor = RenderSystem.getDevice().createTextureView(target.getColorTexture());
        }
        return overlayColor;
    }

    /**
     * Closes that view at once where the target's color is no longer its texture, as after a resize, on a lit frame
     * or one with overlay quads; after a resize with neither it goes when the copies are next freed or the renderer is.
     */
    private void dropStaleOverlayColor(RenderTarget target) {
        if (overlayColor != null && overlayColor.texture() != target.getColorTexture()) {
            closeOverlayColor();
        }
    }

    private void closeOverlayColor() {
        if (overlayColor != null) {
            overlayColor.close();
            overlayColor = null;
        }
    }

    private void closeDepthCopy() {
        closeOverlayColor();
        if (depthCopyView != null) {
            depthCopyView.close();
            depthCopyView = null;
        }
        translucentDepthKept = false;
        if (depthCopy != null) {
            depthCopy.close();
            depthCopy = null;
        }
    }
}

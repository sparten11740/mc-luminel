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
import dev.luminel.backend.Frame;
import dev.luminel.render.ShaderContract.Block;
import java.nio.ByteBuffer;
import java.util.EnumMap;
import java.util.Map;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MappableRingBuffer;
import org.joml.Matrix4f;
//? if <26.2 {
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.OptionalInt;
import org.joml.Vector3f;
import org.joml.Vector4f;
//?} else {
/*import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.PrimitiveTopology;
import dev.luminel.Luminel;
import java.util.Optional;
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
    private final PassClock timer = new QueryPassTimer();
    //?} else {
    /*private final PassClock timer = new TimestampPassTimer();
    /^* Whether a main target of another colour format has been logged, which is done once. ^/
    private boolean warnedFormat;
    *///?}
    /** The usage of the buffers mods' quads are drawn from: vertices written by mapping. */
    private static final int QUADS_USAGE = GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_MAP_WRITE;
    /** The room for mods' quads at first, in bytes; made again twice as large as a frame holds more. */
    private static final int FIRST_QUADS_BYTES = 1 << 14;
    /** A quad's indices in the game's index buffer for quads: two triangles. */
    private static final int QUAD_INDICES = 6;
    /** The game's uniform block of the model-view matrix, as its shaders name it. */
    private static final String TRANSFORMS_UNIFORM = "DynamicTransforms";

    /** Mods' quads, three deep as the uniform blocks are before 26.3; null until first drawn. */
    private MappableRingBuffer quadVertices;
    private GpuTexture sceneCopy;
    private GpuTextureView sceneCopyView;

    /** An RGBA8 texture with its view, and how the pass samples it. */
    private static final class Rgba8 implements Texture {
        private final GpuTexture texture;
        private final GpuTextureView view;
        private final FilterMode filter;

        Rgba8(String label, int width, int height, boolean linear) {
            GpuDevice device = RenderSystem.getDevice();
            //? if <26.2 {
            texture = device.createTexture(() -> label, SAMPLED_COPY_USAGE, TextureFormat.RGBA8, width, height, 1, 1);
            //?} else {
            /*texture = device.createTexture(() -> label, SAMPLED_COPY_USAGE, GpuFormat.RGBA8_UNORM, width, height,
                1, 1);
            *///?}
            view = device.createTextureView(texture);
            filter = linear ? FilterMode.LINEAR : FilterMode.NEAREST;
        }

        @Override
        public void write(int x, int y, int width, int height, ByteBuffer texels) {
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            //? if <26.2 {
            encoder.writeToTexture(texture, texels, NativeImage.Format.RGBA, 0, 0, x, y, width, height);
            //?} else
            /*encoder.writeToTexture(texture, texels, 0, 0, x, y, width, height);*/
        }

        @Override
        public void close() {
            view.close();
            texture.close();
        }

        GpuSampler sampler() {
            return RenderSystem.getSamplerCache().getClampToEdge(filter);
        }
    }

    @Override
    public boolean shipShadows() {
        return false;
    }

    /** From 26.2 the game draws depth reversed, near at 1. */
    @Override
    public float farDepth() {
        //? if <26.2 {
        return 1F;
        //?} else
        /*return 0F;*/
    }

    /** OpenGL's depth runs -1..1 before 26.2; from 26.2 the device says, as Vulkan's runs zero to one. */
    @Override
    public boolean depthZeroToOne() {
        //? if <26.2 {
        return false;
        //?} else
        /*return RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();*/
    }

    /** From 26.2 the target's colour must be in the pipelines' format, as the game refuses a pipeline that differs. */
    @Override
    public boolean ready(Frame frame) {
        RenderTarget target = frame.target();
        if (target.getColorTextureView() == null || target.getDepthTextureView() == null
            || RenderSystem.getProjectionMatrixBuffer() == null || RenderSystem.getShaderFog() == null) {
            return false;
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
            Luminel.LOGGER.warn("The main target's colour is {}, not {}; the lights are not drawn",
                target.getColorTexture().getFormat(), LightPipelines.TARGET_FORMAT);
        }
    }
    *///?}

    @Override
    public Texture texture(String label, int width, int height, boolean linear) {
        return new Rgba8(label, width, height, linear);
    }

    /** On 26.3 only the bytes written are copied in; the shaders read no further. */
    @Override
    public void write(Block block, ByteBuffer written) {
        //? if <26.2 {
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        MappableRingBuffer ring = uniforms.computeIfAbsent(block, DepthLightRenderer::buffer);
        try (GpuBuffer.MappedView view = encoder.mapBuffer(ring.currentBuffer(), false, true)) {
            view.data().put(written);
        }
        //?}
        //? if >=26.2 && <26.3 {
        /*MappableRingBuffer ring = uniforms.computeIfAbsent(block, DepthLightRenderer::buffer);
        try (GpuBufferSlice.MappedView view = ring.currentBuffer().map(false, true)) {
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

    /** The copy is remade at the target's size and in its format. */
    @Override
    public void copyScene(Frame frame) {
        GpuTexture colour = frame.target().getColorTexture();
        GpuDevice device = RenderSystem.getDevice();
        int width = colour.getWidth(0);
        int height = colour.getHeight(0);
        if (sceneCopy == null || sceneCopy.getWidth(0) != width || sceneCopy.getHeight(0) != height) {
            closeSceneCopy();
            sceneCopy = device.createTexture(() -> "Luminel scene copy", SAMPLED_COPY_USAGE, colour.getFormat(), width,
                height, 1, 1);
            sceneCopyView = device.createTextureView(sceneCopy);
        }
        device.createCommandEncoder().copyTextureToTexture(colour, sceneCopy, 0, 0, 0, 0, 0, width, height);
    }

    @Override
    public void draw(Frame frame, Pass pass) {
        RenderTarget target = frame.target();
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        //? if <26.2 {
        try (RenderPass drawn = encoder.createRenderPass(() -> "Luminel depth lights", target.getColorTextureView(),
            OptionalInt.empty())) {
        //?} else {
        /*try (RenderPass drawn = encoder.createRenderPass(() -> "Luminel depth lights", target.getColorTextureView(),
            Optional.empty())) {
        *///?}
            setPipeline(drawn, pass.standIn() ? LightPipelines.standIn() : LightPipelines.lights());
            drawn.setUniform(LightPipelines.PROJECTION_UNIFORM, RenderSystem.getProjectionMatrixBuffer());
            drawn.setUniform(LightPipelines.FOG_UNIFORM, RenderSystem.getShaderFog());
            for (Block block : Block.WITHOUT_SHIPS) {
                //? if <26.3 {
                drawn.setUniform(block.shaderName(), uniforms.get(block).currentBuffer());
                //?} else
                /*drawn.setUniform(block.shaderName(), uniforms.get(block));*/
            }
            bind(drawn, ShaderContract.DEPTH_SAMPLER, target.getDepthTextureView(), nearest);
            bind(drawn, ShaderContract.SCENE_SAMPLER, sceneCopyView, nearest);
            bind(drawn, ShaderContract.LIGHTMAP_SAMPLER, lightmap(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            bind(drawn, ShaderContract.VOLUME_SAMPLER, pass.volumes());
            bind(drawn, ShaderContract.TILE_SAMPLER, pass.tiles());
            bind(drawn, ShaderContract.GAME_LIGHT_SAMPLER, pass.gameLight());
            if (pass.standIn()) {
                bind(drawn, ShaderContract.GAME_LIGHT_WITHOUT_SAMPLER, pass.gameLightWithout());
            }
            drawQuad(drawn);
        }
        //? if <26.3
        uniforms.values().forEach(MappableRingBuffer::rotate);
    }

    /**
     * Drawn in a pass of their own onto the target's colour against its depth, through the game's projection, fog
     * and its block for the model-view matrix, as the game draws its own coloured quads.
     */
    @Override
    public void drawQuads(Frame frame, ByteBuffer corners, int quads, boolean fogged) {
        int indexCount = quads * QUAD_INDICES;
        GpuBuffer vertices = quadVertices(corners);
        //? if <26.2 {
        GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(frame.modelView(),
            new Vector4f(1F, 1F, 1F, 1F), new Vector3f(), new Matrix4f());
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
        //?} else {
        /*GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f(frame.modelView()));
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        *///?}
        GpuBuffer indexBuffer = indices.getBuffer(indexCount);
        try (RenderPass drawn = quadsPass(frame.target())) {
            setPipeline(drawn, LightPipelines.quads(fogged));
            RenderSystem.bindDefaultUniforms(drawn);
            drawn.setUniform(TRANSFORMS_UNIFORM, transforms);
            drawn.setIndexBuffer(indexBuffer, indices.type());
            //? if <26.2 {
            drawn.setVertexBuffer(0, vertices);
            drawn.drawIndexed(0, 0, indexCount, 1);
            //?} else {
            /*drawn.setVertexBuffer(0, vertices.slice());
            drawn.drawIndexed(indexCount, 1, 0, 0, 0);
            *///?}
        }
        quadVertices.rotate();
    }

    /** A pass onto the target's colour and depth, clearing neither. */
    private static RenderPass quadsPass(RenderTarget target) {
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        //? if <26.2 {
        return encoder.createRenderPass(() -> "Luminel lit quads", target.getColorTextureView(), OptionalInt.empty(),
            target.getDepthTextureView(), OptionalDouble.empty());
        //?} else {
        /*return encoder.createRenderPass(() -> "Luminel lit quads", target.getColorTextureView(), Optional.empty(),
            target.getDepthTextureView(), OptionalDouble.empty());
        *///?}
    }

    /** Writes the quads' corners into the buffer this frame draws from, made again larger if they outgrow it. */
    private GpuBuffer quadVertices(ByteBuffer corners) {
        if (quadVertices == null || quadVertices.size() < corners.remaining()) {
            int room = quadVertices == null ? FIRST_QUADS_BYTES : quadVertices.size();
            closeQuads();
            quadVertices = new MappableRingBuffer(() -> "Luminel lit quads", QUADS_USAGE,
                Math.max(room, Integer.highestOneBit(corners.remaining() - 1) * 2));
        }
        GpuBuffer vertices = quadVertices.currentBuffer();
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
    }

    /** 26.3 has the game compile the pipeline as it is first drawn with. */
    private static void setPipeline(RenderPass drawn, RenderPipeline pipeline) {
        //? if <26.3 {
        drawn.setPipeline(pipeline);
        //?} else
        /*drawn.setPipeline(RenderSystem.getCompiledPipeline(pipeline));*/
    }

    private static void bind(RenderPass drawn, String sampler, Texture texture) {
        Rgba8 bound = (Rgba8) texture;
        bind(drawn, sampler, bound.view, bound.sampler());
    }

    /** 26.3 binds a texture as it does a uniform. */
    private static void bind(RenderPass drawn, String name, GpuTextureView view, GpuSampler sampler) {
        //? if <26.3 {
        drawn.bindTexture(name, view, sampler);
        //?} else
        /*drawn.setUniform(name, view, sampler);*/
    }

    /** Draws the quad's six vertices, placed by the shader; before 26.2 through the game's sequential index buffer. */
    private static void drawQuad(RenderPass pass) {
        //? if <26.2 {
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.TRIANGLES);
        pass.setIndexBuffer(indices.getBuffer(QUAD_VERTICES), indices.type());
        pass.drawIndexed(0, 0, QUAD_VERTICES, 1);
        //?} else
        /*pass.draw(QUAD_VERTICES, 1, 0, 0);*/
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
    public void release() {
        closeSceneCopy();
        closeQuads();
        //? if <26.3 {
        uniforms.values().forEach(MappableRingBuffer::close);
        //?} else
        /*uniforms.values().forEach(GpuBuffer::close);*/
        uniforms.clear();
    }

    private void closeSceneCopy() {
        if (sceneCopyView != null) {
            sceneCopyView.close();
            sceneCopyView = null;
        }
        if (sceneCopy != null) {
            sceneCopy.close();
            sceneCopy = null;
        }
    }
}

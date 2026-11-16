package dev.luminel.render;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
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
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MappableRingBuffer;
//? if <26.2 {
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.OptionalInt;
//?} else {
/*import com.mojang.blaze3d.GpuFormat;
import java.util.Optional;
*///?}

/**
 * The GPU calls of our renderer ({@link DepthLights}) on the render pipeline API of 1.21.11, 26.1 and 26.2: the pass
 * goes on after the opaque terrain and entities, its quad drawn through the game's own projection buffer, which
 * carries the view bobbing the depth was drawn with, by the pipelines of {@link LightPipelines}. Nothing of the game's
 * own terrain shaders is touched, so it draws the same under Sodium.
 */
public final class DepthLightRenderer implements DepthGpu {
    /** The usage of the uniform blocks' buffers: a uniform buffer written by mapping it. */
    private static final int UNIFORM_USAGE = GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE;
    /** The vertices of the quad the lights are drawn with: two triangles. */
    private static final int QUAD_VERTICES = 6;
    /** The usage of a texture to sample that is copied or written into. */
    private static final int SAMPLED_COPY_USAGE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING;
    /** The blocks the shaders of these versions read: all but the ships' shadows'. */
    private static final Block[] BLOCKS = {Block.FRAME, Block.LIGHTS, Block.QUAD, Block.SHADOWS};

    private final PassTimer timer = new PassTimer();
    /** The uniform blocks, each three deep so a frame never writes the buffer the one before still reads. */
    private final Map<Block, MappableRingBuffer> uniforms = new EnumMap<>(Block.class);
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

    /** 26.2 draws depth reversed, near at 1. */
    @Override
    public float farDepth() {
        //? if <26.2 {
        return 1F;
        //?} else
        /*return 0F;*/
    }

    /** OpenGL before 26.2 moves depth from -1..1; from 26.2 the device says, as Vulkan's holds it as it is. */
    @Override
    public boolean depthZeroToOne() {
        //? if <26.2 {
        return false;
        //?} else
        /*return RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();*/
    }

    @Override
    public boolean ready(Frame frame) {
        RenderTarget target = frame.target();
        return target.getColorTextureView() != null && target.getDepthTextureView() != null
            && RenderSystem.getProjectionMatrixBuffer() != null;
    }

    @Override
    public Texture texture(String label, int width, int height, boolean linear) {
        return new Rgba8(label, width, height, linear);
    }

    @Override
    public void write(Block block, ByteBuffer written) {
        MappableRingBuffer ring = uniforms.computeIfAbsent(block, DepthLightRenderer::ring);
        //? if <26.2 {
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        try (GpuBuffer.MappedView view = encoder.mapBuffer(ring.currentBuffer(), false, true)) {
        //?} else
        /*try (GpuBufferSlice.MappedView view = ring.currentBuffer().map(false, true)) {*/
            view.data().put(written);
        }
    }

    private static MappableRingBuffer ring(Block block) {
        return new MappableRingBuffer(() -> "Luminel " + block.shaderName(), UNIFORM_USAGE, block.bytes());
    }

    /** The copy is remade at the target's size and in its format. */
    @Override
    public void copyScene(Frame frame) {
        GpuTexture colour = frame.target().getColorTexture();
        GpuDevice device = RenderSystem.getDevice();
        if (sceneCopy == null || sceneCopy.getWidth(0) != colour.getWidth(0)
            || sceneCopy.getHeight(0) != colour.getHeight(0)) {
            closeSceneCopy();
            sceneCopy = device.createTexture(() -> "Luminel scene copy", SAMPLED_COPY_USAGE, colour.getFormat(),
                colour.getWidth(0), colour.getHeight(0), 1, 1);
            sceneCopyView = device.createTextureView(sceneCopy);
        }
        device.createCommandEncoder().copyTextureToTexture(colour, sceneCopy, 0, 0, 0, 0, 0, colour.getWidth(0),
            colour.getHeight(0));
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
            drawn.setPipeline(pass.standIn() ? LightPipelines.standIn() : LightPipelines.lights());
            drawn.setUniform(LightPipelines.PROJECTION_UNIFORM, RenderSystem.getProjectionMatrixBuffer());
            for (Block block : BLOCKS) {
                drawn.setUniform(block.shaderName(), uniforms.get(block).currentBuffer());
            }
            drawn.bindTexture(ShaderContract.DEPTH_SAMPLER, target.getDepthTextureView(), nearest);
            drawn.bindTexture(ShaderContract.SCENE_SAMPLER, sceneCopyView, nearest);
            drawn.bindTexture(ShaderContract.LIGHTMAP_SAMPLER, lightmap(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            bind(drawn, ShaderContract.VOLUME_SAMPLER, pass.volumes());
            bind(drawn, ShaderContract.TILE_SAMPLER, pass.tiles());
            bind(drawn, ShaderContract.GAME_LIGHT_SAMPLER, pass.gameLight());
            if (pass.standIn()) {
                bind(drawn, ShaderContract.GAME_LIGHT_WITHOUT_SAMPLER, pass.gameLightWithout());
            }
            drawQuad(drawn);
        }
        uniforms.values().forEach(MappableRingBuffer::rotate);
    }

    private static void bind(RenderPass drawn, String sampler, Texture texture) {
        Rgba8 bound = (Rgba8) texture;
        drawn.bindTexture(sampler, bound.view, bound.sampler());
    }

    /**
     * Draws the quad, six vertices the vertex shader places from their numbers alone. Before 26.2 such a draw goes
     * through an index buffer, the game's own of indices counting up; from 26.2 it needs none.
     */
    private static void drawQuad(RenderPass pass) {
        //? if <26.2 {
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.TRIANGLES);
        pass.setIndexBuffer(indices.getBuffer(QUAD_VERTICES), indices.type());
        pass.drawIndexed(0, 0, QUAD_VERTICES, 1);
        //?} else
        /*pass.draw(QUAD_VERTICES, 1, 0, 0);*/
    }

    /**
     * The game's lightmap as the level was drawn with it this frame, a texel for each block and sky light level; 26.1
     * renamed its class and hands its view from the game renderer.
     */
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
        uniforms.values().forEach(MappableRingBuffer::close);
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

package dev.luminel.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.luminel.Luminel;
import dev.luminel.backend.Frame;
import dev.luminel.render.ShaderContract.Block;
import java.nio.ByteBuffer;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;

/**
 * The GPU calls of our renderer ({@link DepthLights}) on 26.3's GPU API: the game's main pass is one render pass from
 * the opaque terrain to the translucent, which nothing may open another pass inside of, and the depth cannot be read
 * while that pass draws into it; so the lights go on after it, over translucent terrain too, their quad drawn through
 * the game's own projection buffer by the pipelines of {@link LightPipelines}.
 */
public final class DepthLightRenderer implements DepthGpu {
    /** The usage of the uniform blocks' buffers: a uniform buffer written by copying into it. */
    private static final int UNIFORM_USAGE = GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST;
    /** The vertices of the quad the lights are drawn with: two triangles. */
    private static final int QUAD_VERTICES = 6;
    /** The usage of a texture to sample that is copied or written into. */
    private static final int SAMPLED_COPY_USAGE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING;
    /** The blocks this version's shaders read: all but the ships' shadows'. */
    private static final Block[] BLOCKS = {Block.FRAME, Block.LIGHTS, Block.QUAD, Block.SHADOWS};

    private final PassTimer timer = new PassTimer();
    /** The uniform blocks. Each is written in the command stream before the pass reads it, so one buffer is enough. */
    private final Map<Block, GpuBuffer> uniforms = new EnumMap<>(Block.class);
    private GpuTexture sceneCopy;
    private GpuTextureView sceneCopyView;
    /** Whether a main target of another colour format has been logged, which is done once. */
    private boolean warnedFormat;

    /** An RGBA8 texture with its view, and how the pass samples it. */
    private static final class Rgba8 implements Texture {
        private final GpuTexture texture;
        private final GpuTextureView view;
        private final FilterMode filter;

        Rgba8(String label, int width, int height, boolean linear) {
            GpuDevice device = RenderSystem.getDevice();
            texture = device.createTexture(() -> label, SAMPLED_COPY_USAGE, GpuFormat.RGBA8_UNORM, width, height, 1, 1);
            view = device.createTextureView(texture);
            filter = linear ? FilterMode.LINEAR : FilterMode.NEAREST;
        }

        @Override
        public void write(int x, int y, int width, int height, ByteBuffer texels) {
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, texels, 0, 0, x, y, width, height);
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

    /** 26.3 draws depth reversed, near at 1. */
    @Override
    public float farDepth() {
        return 0F;
    }

    /** As the device says: Vulkan's depth is held as it is, and OpenGL's with clip control. */
    @Override
    public boolean depthZeroToOne() {
        return RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
    }

    /**
     * The target must hold colour and depth, its colour in the format the pipelines are built for, since the game
     * refuses a pipeline whose format differs from its target's.
     */
    @Override
    public boolean ready(Frame frame) {
        RenderTarget target = frame.target();
        if (target.getColorTexture() == null || target.getDepthTextureView() == null
            || RenderSystem.getProjectionMatrixBuffer() == null) {
            return false;
        }
        if (target.getColorTexture().getFormat() == LightPipelines.TARGET_FORMAT) {
            return true;
        }
        if (!warnedFormat) {
            warnedFormat = true;
            Luminel.LOGGER.warn("The main target's colour is {}, not {}; the lights are not drawn",
                target.getColorTexture().getFormat(), LightPipelines.TARGET_FORMAT);
        }
        return false;
    }

    @Override
    public Texture texture(String label, int width, int height, boolean linear) {
        return new Rgba8(label, width, height, linear);
    }

    /** Only the bytes written are copied in; the shaders read no further. */
    @Override
    public void write(Block block, ByteBuffer written) {
        GpuBuffer buffer = uniforms.computeIfAbsent(block, DepthLightRenderer::buffer);
        RenderSystem.getDevice().createCommandEncoder().writeToBuffer(buffer.slice(0, written.remaining()), written);
    }

    private static GpuBuffer buffer(Block block) {
        return RenderSystem.getDevice().createBuffer(() -> "Luminel " + block.shaderName(), UNIFORM_USAGE,
            block.bytes());
    }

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
        try (RenderPass drawn = encoder.createRenderPass(() -> "Luminel depth lights", target.getColorTextureView(),
            Optional.empty())) {
            drawn.setPipeline(RenderSystem.getCompiledPipeline(pass.standIn() ? LightPipelines.standIn()
                : LightPipelines.lights()));
            drawn.setUniform(LightPipelines.PROJECTION_UNIFORM, RenderSystem.getProjectionMatrixBuffer());
            for (Block block : BLOCKS) {
                drawn.setUniform(block.shaderName(), uniforms.get(block));
            }
            drawn.setUniform(ShaderContract.DEPTH_SAMPLER, target.getDepthTextureView(), nearest);
            drawn.setUniform(ShaderContract.SCENE_SAMPLER, sceneCopyView, nearest);
            drawn.setUniform(ShaderContract.LIGHTMAP_SAMPLER, Minecraft.getInstance().gameRenderer.levelLightmap(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            bind(drawn, ShaderContract.VOLUME_SAMPLER, pass.volumes());
            bind(drawn, ShaderContract.TILE_SAMPLER, pass.tiles());
            bind(drawn, ShaderContract.GAME_LIGHT_SAMPLER, pass.gameLight());
            if (pass.standIn()) {
                bind(drawn, ShaderContract.GAME_LIGHT_WITHOUT_SAMPLER, pass.gameLightWithout());
            }
            drawn.draw(QUAD_VERTICES, 1, 0, 0);
        }
    }

    private static void bind(RenderPass drawn, String sampler, Texture texture) {
        Rgba8 bound = (Rgba8) texture;
        drawn.setUniform(sampler, bound.view, bound.sampler());
    }

    @Override
    public PassClock clock() {
        return timer;
    }

    @Override
    public void release() {
        closeSceneCopy();
        uniforms.values().forEach(GpuBuffer::close);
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

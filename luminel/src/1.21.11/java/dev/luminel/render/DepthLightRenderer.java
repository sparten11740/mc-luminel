package dev.luminel.render;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import dev.luminel.api.Light;
import dev.luminel.backend.Backend;
import dev.luminel.backend.DrawnLight;
import dev.luminel.backend.Frame;
import dev.luminel.lights.LightKind;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MappableRingBuffer;
//? if <26.2 {
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.OptionalInt;
//?} else
/*import java.util.Optional;*/

/**
 * Our own backend on 1.21.11, 26.1 and 26.2: lights the opaque world from its depth buffer alone, in one pass after the
 * opaque terrain and entities are drawn, drawing the lights as quads over only the part of the screen they can reach
 * ({@link LightVolume}), lights crowding the same part sharing one ({@link LightQuads}), all of them in one instanced
 * draw, so that a light costs the pixels it covers rather than the whole screen. Each pixel's position comes back from
 * its depth and the game's own projection buffer, inverted in the shader so it carries the view bobbing the depth was
 * drawn with; a pixel beyond the reach of its quad's lights is let go there, and the rest take their normal from the
 * positions of their neighbours and the lights in reach, blended into the main colour target over the quads before,
 * shaped by a copy of the scene taken before the first and, in the default shaping, by the game's lightmap, which tells
 * the colour of the game's own light where each light hangs. Every light is drawn as the stretch between its ends, lit
 * from the nearest point of it, so a point light is a stretch of no length and a segment light is drawn whole. Nothing
 * of the game's own terrain shaders is touched, so it draws the same under Sodium. Depth alone cannot tell that a wall
 * stands between a light and a surface, so for the lights that ask for shadows each pixel marches a ray to the light
 * through the grid of blocks that stop light round the camera ({@link OcclusionGrid}), which the client keeps and this
 * renderer uploads, the slots that changed, to texel buffers once a frame.
 */
public final class DepthLightRenderer implements Backend {
    /** The usage of the uniform blocks' buffers: a uniform buffer written by mapping it. */
    private static final int UNIFORM_USAGE = GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE;
    /** The vertices of a light's quad: two triangles. */
    private static final int QUAD_VERTICES = 6;
    /** The usage of the grid's buffer: a texel buffer the shader reads, written in runs of changed slots. */
    private static final int GRID_USAGE = GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER | GpuBuffer.USAGE_COPY_DST;
    /** The usage of the scene copy: a texture to sample that the colour target is copied into. */
    private static final int SCENE_COPY_USAGE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING;
    /** The depth the depth buffer is cleared to, where nothing was drawn: 26.2 draws depth reversed, near at 1. */
    //? if <26.2 {
    private static final float FAR_DEPTH = 1F;
    //?} else
    /*private static final float FAR_DEPTH = 0F;*/

    private final ShapingSetting shaping;
    private final PassTimer timer = new PassTimer();
    /** The uniform blocks, each three deep so a frame never writes the buffer the one before still reads. */
    private MappableRingBuffer frameUniforms;
    private MappableRingBuffer lightUniforms;
    private MappableRingBuffer volumeUniforms;
    /**
     * The grid of blocks that stop light and its coarse level of bricks, as the shader reads them: bound every frame,
     * and written only by the frames that march shadows, which no light reads otherwise.
     */
    private GpuBuffer grid;
    private GpuBuffer bricks;
    private GpuTexture sceneCopy;
    private GpuTextureView sceneCopyView;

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
    public boolean drawsShadows() {
        return true;
    }

    @Override
    public void draw(Frame frame, List<? extends DrawnLight> lights) {
        if (lights.isEmpty()) {
            timer.forget();
            return;
        }
        RenderTarget target = frame.target();
        GpuBufferSlice projection = RenderSystem.getProjectionMatrixBuffer();
        if (target.getColorTextureView() == null || target.getDepthTextureView() == null || projection == null) {
            return;
        }
        List<? extends DrawnLight> taken = lights.subList(0, Math.min(lights.size(), LightBlocks.MAX_LIGHTS));
        GpuDevice device = RenderSystem.getDevice();
        CommandEncoder encoder = device.createCommandEncoder();
        if (frameUniforms == null) {
            frameUniforms = new MappableRingBuffer(() -> "Luminel frame", UNIFORM_USAGE, LightBlocks.FRAME_BYTES);
            lightUniforms = new MappableRingBuffer(() -> "Luminel lights", UNIFORM_USAGE, LightBlocks.LIGHTS_BYTES);
            volumeUniforms = new MappableRingBuffer(() -> "Luminel volumes", UNIFORM_USAGE,
                LightBlocks.VOLUMES_BYTES);
            grid = device.createBuffer(() -> "Luminel occlusion grid", GRID_USAGE, OcclusionGrid.BYTES);
            bricks = device.createBuffer(() -> "Luminel occlusion bricks", GRID_USAGE, OcclusionGrid.BRICK_BYTES);
        }
        int count = writeLights(encoder, frame, taken);
        if (count == 0) {
            timer.forget();
            return;
        }
        writeFrame(encoder, frame, count);
        uploadGrid(encoder, frame.occlusion());
        Shaping mode = shaping.current();
        timer.begin(encoder);
        copyScene(device, encoder, target);
        //? if <26.2 {
        try (RenderPass pass = encoder.createRenderPass(() -> "Luminel depth lights", target.getColorTextureView(),
            OptionalInt.empty())) {
        //?} else {
        /*try (RenderPass pass = encoder.createRenderPass(() -> "Luminel depth lights", target.getColorTextureView(),
            Optional.empty())) {
        *///?}
            pass.setPipeline(LightPipelines.of(mode));
            pass.setUniform(LightPipelines.PROJECTION_UNIFORM, projection);
            pass.setUniform(LightPipelines.FRAME_UNIFORM, frameUniforms.currentBuffer());
            pass.setUniform(LightPipelines.LIGHTS_UNIFORM, lightUniforms.currentBuffer());
            pass.setUniform(LightPipelines.VOLUMES_UNIFORM, volumeUniforms.currentBuffer());
            pass.setUniform(LightPipelines.GRID_UNIFORM, grid);
            pass.setUniform(LightPipelines.BRICKS_UNIFORM, bricks);
            pass.bindTexture(LightPipelines.DEPTH_SAMPLER, target.getDepthTextureView(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.bindTexture(LightPipelines.SCENE_SAMPLER, sceneCopyView,
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            if (mode.readsGameLight()) {
                pass.bindTexture(LightPipelines.LIGHTMAP_SAMPLER, lightmap(),
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            }
            drawQuads(pass, count);
        }
        timer.end(encoder);
        frameUniforms.rotate();
        lightUniforms.rotate();
        volumeUniforms.rotate();
    }

    /**
     * Draws the quads of {@code count} lights in one instanced draw, an instance of six vertices a light, which the
     * vertex shader places from their instance and vertex numbers alone, leaving empty those of lights drawn by
     * another's quad. Before 26.2 an instanced draw goes through an index buffer, the game's own of indices counting
     * up; from 26.2 it needs none.
     */
    private static void drawQuads(RenderPass pass, int count) {
        //? if <26.2 {
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.TRIANGLES);
        pass.setIndexBuffer(indices.getBuffer(QUAD_VERTICES), indices.type());
        pass.drawIndexed(0, 0, QUAD_VERTICES, count);
        //?} else
        /*pass.draw(QUAD_VERTICES, count, 0, 0);*/
    }

    /**
     * The game's lightmap as the level was drawn with it this frame, a texel for each block and sky light level, which
     * the default shaping reads to take the game's own light out of what a surface shows; 26.1 renamed its class and
     * hands its view from the game renderer.
     */
    private static GpuTextureView lightmap() {
        //? if <26.1 {
        return Minecraft.getInstance().gameRenderer.lightTexture().getTextureView();
        //?} else
        /*return Minecraft.getInstance().gameRenderer.levelLightmap();*/
    }

    @Override
    public String report() {
        return timer.report();
    }

    /** Fills this frame's uniform block, as {@link LightBlocks} lays it out. */
    private void writeFrame(CommandEncoder encoder, Frame frame, int count) {
        //? if <26.2 {
        try (GpuBuffer.MappedView view = encoder.mapBuffer(frameUniforms.currentBuffer(), false, true)) {
        //?} else
        /*try (GpuBufferSlice.MappedView view = frameUniforms.currentBuffer().map(false, true)) {*/
            LightBlocks.writeFrame(view.data(), frame.target().width, frame.target().height, count, depthZeroToOne(),
                FAR_DEPTH, frame.modelView(), frame.cameraPos());
        }
    }

    /**
     * Writes the slots of the grid of blocks that stop light changed since the last upload into the grid's buffers,
     * their blocks and their bricks, when the frame marches shadows; the grid hands every slot over the first time, so
     * the buffers start as it does.
     */
    private void uploadGrid(CommandEncoder encoder, OcclusionGrid occlusion) {
        if (occlusion != null) {
            occlusion.upload((offset, bytes) -> encoder.writeToBuffer(grid.slice(offset, bytes.remaining()), bytes),
                (offset, bytes) -> encoder.writeToBuffer(bricks.slice(offset, bytes.remaining()), bytes));
        }
    }

    /**
     * Whether the device's depth buffer holds clip-space depth as it is, from 0 to 1, as Vulkan's does and OpenGL's
     * with clip control on 26.2; OpenGL before 26.2 moves it from -1..1.
     */
    private static boolean depthZeroToOne() {
        //? if <26.2 {
        return false;
        //?} else
        /*return RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();*/
    }

    /**
     * Fills the lights' uniform block and their volumes', as {@link LightBlocks} lays them out, with the lights
     * reaching anything in front of the camera; how many those are.
     */
    private int writeLights(CommandEncoder encoder, Frame frame, List<? extends DrawnLight> taken) {
        //? if <26.2 {
        try (GpuBuffer.MappedView lights = encoder.mapBuffer(lightUniforms.currentBuffer(), false, true);
             GpuBuffer.MappedView volumes = encoder.mapBuffer(volumeUniforms.currentBuffer(), false, true)) {
        //?} else {
        /*try (GpuBufferSlice.MappedView lights = lightUniforms.currentBuffer().map(false, true);
             GpuBufferSlice.MappedView volumes = volumeUniforms.currentBuffer().map(false, true)) {
        *///?}
            return LightBlocks.writeLightsAndVolumes(lights.data(), volumes.data(), frame.modelView(),
                frame.cameraPos(), taken, GameLight::texelOf, frame.occlusion() != null);
        }
    }

    /**
     * Copies the colour target into the scene copy, remade at the target's size, since a pass cannot read what it
     * writes: every mode shapes its light by the scene as it was before any light, the default by the headroom each
     * surface had left, so the copy is taken once a frame lights are drawn, before the first quad.
     */
    private void copyScene(GpuDevice device, CommandEncoder encoder, RenderTarget target) {
        GpuTexture colour = target.getColorTexture();
        if (sceneCopy == null || sceneCopy.getWidth(0) != colour.getWidth(0)
            || sceneCopy.getHeight(0) != colour.getHeight(0)) {
            closeSceneCopy();
            sceneCopy = device.createTexture(() -> "Luminel scene copy", SCENE_COPY_USAGE, colour.getFormat(),
                colour.getWidth(0), colour.getHeight(0), 1, 1);
            sceneCopyView = device.createTextureView(sceneCopy);
        }
        encoder.copyTextureToTexture(colour, sceneCopy, 0, 0, 0, 0, 0, colour.getWidth(0), colour.getHeight(0));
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

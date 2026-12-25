package dev.luminel.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import dev.luminel.backend.Frame;
import dev.luminel.render.ShaderContract.Block;
import java.util.List;

/**
 * The GPU calls of the lights' beams in the air ({@link Haze}) on 1.21.11's GPU API: into two targets as
 * {@link HalfLightTarget} makes them, the depths and the beams' sum, which runs past 1.
 */
final class HazeDraws implements HazeGpu {
    /** What a frame of plain beams alone is drawn by, and one with rich ones too, those last. */
    private static final List<RenderPipeline> PLAIN = List.of(LightPipelines.HAZE_DEPTHS, LightPipelines.HAZE,
        LightPipelines.HAZE_PICTURE);
    private static final List<RenderPipeline> ALL = List.of(LightPipelines.HAZE_DEPTHS, LightPipelines.HAZE,
        LightPipelines.HAZE_PICTURE, LightPipelines.HAZE_RICH);
    //? if >=26.3 {
    /*/^* What a frame whose clear things tell how opaque they are is drawn by besides. ^/
    private static final List<RenderPipeline> BY_ALPHA = List.of(LightPipelines.HAZE_BY_ALPHA,
        LightPipelines.ALPHA_EMPTIED, LightPipelines.ALPHA_FILLED);
    *///?}

    /** What holds the blocks, and keeps the depth before a frame's water and glass or with them. */
    private final DepthLightRenderer lights;
    private final PassClock clock;
    private final HalfLightTarget depthTarget = new HalfLightTarget();
    private final HalfLightTarget sumTarget = new HalfLightTarget();
    private final DepthLightRenderer.ColorCopy pictureCopy =
        new DepthLightRenderer.ColorCopy("Luminel haze picture copy");
    /** The frame whose picture's alpha is emptied, or null. */
    private Frame emptied;

    HazeDraws(DepthLightRenderer lights, PassClock clock) {
        this.lights = lights;
        this.clock = clock;
    }

    @Override
    public boolean ready(boolean rich) {
        return LatePipelines.PROGRAMS.ready(rich ? ALL : PLAIN);
    }

    @Override
    public boolean refused() {
        return LatePipelines.PROGRAMS.refused(PLAIN);
    }

    @Override
    public void draw(Frame frame, DepthGpu.Pass pass, HazeBlock.Beams beams, int spacing) {
        GpuTextureView depths = depthTarget.view(frame.target(), spacing);
        GpuTextureView sum = sumTarget.view(frame.target(), spacing);
        RenderPipeline picture = emptied == null ? LightPipelines.HAZE_PICTURE : LightPipelines.HAZE_BY_ALPHA;
        GpuTextureView shown = emptied == null ? null : lights.copied(frame, pictureCopy);
        Drawing drawing = new Drawing(frame, pass, depths, sum, lights.masks(pass), shown);
        lights.readyUnread(LightPipelines.HAZE);
        try (RenderPass drawn = into(LightPipelines.HAZE_DEPTHS, depths, true)) {
            quads(drawn, LightPipelines.HAZE_DEPTHS, drawing, HazeBlock.DEPTHS_QUAD, 1);
        }
        try (RenderPass drawn = into(LightPipelines.HAZE, sum, true)) {
            quads(drawn, LightPipelines.HAZE, drawing, HazeBlock.FIRST_BEAM, beams.plain());
            quads(drawn, LightPipelines.HAZE_RICH, drawing, HazeBlock.FIRST_BEAM + beams.plain(), beams.rich());
        }
        try (RenderPass drawn = into(picture, frame.target().getColorTextureView(), false)) {
            quads(drawn, picture, drawing, HazeBlock.PICTURE_QUAD, 1);
        }
    }
    //? if >=26.3 {

    /*/^* The game blends its clear things into the picture last, alpha as well, whatever it draws them with. ^/
    @Override
    public boolean emptyAlpha(Frame frame) {
        if (!lights.shaderTransparency() || !LatePipelines.PROGRAMS.ready(BY_ALPHA)) {
            return false;
        }
        writeAlpha(frame, LightPipelines.ALPHA_EMPTIED);
        emptied = frame;
        return true;
    }

    @Override
    public void fillAlpha() {
        if (emptied != null) {
            writeAlpha(emptied, LightPipelines.ALPHA_FILLED);
            emptied = null;
        }
    }

    private static void writeAlpha(Frame frame, RenderPipeline pipeline) {
        try (RenderPass drawn = into(pipeline, frame.target().getColorTextureView(), false)) {
            DepthLightRenderer.setPipeline(drawn, pipeline);
            drawn.draw(DepthLightRenderer.TRIANGLE_VERTICES, 1, 0, 0);
        }
    }
    *///?}

    /**
     * What the pipelines read: a frame, its lights' pass, the depths of each texel's pixels, the beams' sum, the
     * masks' texture and the picture so far, null where none reads it.
     */
    private record Drawing(Frame frame, DepthGpu.Pass pass, GpuTextureView depths, GpuTextureView sum,
        DepthGpu.Texture masks, GpuTextureView picture) {
    }

    private static RenderPass into(RenderPipeline pipeline, GpuTextureView view, boolean cleared) {
        return DepthLightRenderer.passInto("Luminel haze", pipeline, view, cleared);
    }

    /** Draws so many of the block's quads by a pipeline, bound what it reads; none for 0. */
    private void quads(RenderPass drawn, RenderPipeline pipeline, Drawing by, int first, int count) {
        if (count == 0) {
            return;
        }
        DepthLightRenderer.setPipeline(drawn, pipeline);
        drawn.setUniform(LightPipelines.PROJECTION_UNIFORM, RenderSystem.getProjectionMatrixBuffer());
        if (LightPipelines.samplers(pipeline).contains(ShaderContract.VOLUME_SAMPLER)) {
            drawn.setUniform(LightPipelines.FOG_UNIFORM, RenderSystem.getShaderFog());
            lights.bindBlocks(drawn, Block.HAZE_BEAMS);
        } else {
            lights.bindBlocks(drawn, List.of(Block.HAZE));
        }
        GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        GpuSampler linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        DepthLightRenderer.bind(drawn, pipeline, ShaderContract.DEPTH_SAMPLER, lights.beamDepth(by.frame, false),
            nearest);
        DepthLightRenderer.bind(drawn, pipeline, ShaderContract.DEPTH_BEFORE_SAMPLER,
            lights.beamDepth(by.frame, true), nearest);
        DepthLightRenderer.bind(drawn, pipeline, ShaderContract.HAZE_DEPTH_SAMPLER, by.depths, linear);
        DepthLightRenderer.bind(drawn, pipeline, ShaderContract.HAZE_SAMPLER, by.sum, linear);
        DepthLightRenderer.bind(drawn, pipeline, ShaderContract.VOLUME_SAMPLER, by.pass.volumes());
        DepthLightRenderer.bind(drawn, pipeline, ShaderContract.MASK_SAMPLER, by.masks);
        DepthLightRenderer.bind(drawn, pipeline, ShaderContract.PICTURE_SAMPLER, by.picture, nearest);
        lights.bindUnread(drawn, pipeline);
        DepthLightRenderer.drawQuads(drawn, first, count);
    }

    @Override
    public PassClock clock() {
        return clock;
    }

    @Override
    public void release() {
        depthTarget.close();
        sumTarget.close();
        pictureCopy.close();
    }
}

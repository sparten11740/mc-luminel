package dev.luminel.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.luminel.Luminel;
import dev.luminel.backend.Frame;
import dev.luminel.render.ShaderContract.Block;
import java.util.List;
import java.util.Set;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * The GPU calls of the lights' beams in the air ({@link Haze}) on 1.21.1, in plain OpenGL: into two targets of floats,
 * the depths and the beams' sum, which runs past 1, and from them into the main color alone, whose depth they read.
 */
final class HazeDraws implements HazeGpu {
    private static final Set<Block> QUADS_ALONE = Set.of(Block.HAZE);
    private static final LateShaders.Late DEPTHS = late("haze_depths", QUADS_ALONE);
    private static final LateShaders.Late BEAM = late("haze", LightShaders.HAZE_BLOCKS);
    private static final LateShaders.Late RICH_BEAM = late("haze_rich", LightShaders.HAZE_BLOCKS);
    private static final LateShaders.Late PICTURE = late("haze_composite", QUADS_ALONE);
    /** What a frame of plain beams alone is drawn by, and one with rich ones too, those last. */
    private static final List<LateShaders.Late> PLAIN = List.of(DEPTHS, BEAM, PICTURE);
    private static final List<LateShaders.Late> ALL = List.of(DEPTHS, BEAM, PICTURE, RICH_BEAM);
    /** What the targets are cleared to before each frame's beams. */
    private static final float[] NONE = {0F, 0F, 0F, 0F};

    /** What holds the blocks and the framebuffer of the main color, and keeps the depth before water and glass. */
    private final DepthLightRenderer lights;
    private final PassClock clock;
    private final HalfLightTarget depths = new HalfLightTarget(false);
    private final HalfLightTarget sum = new HalfLightTarget(false);

    HazeDraws(DepthLightRenderer lights, PassClock clock) {
        this.lights = lights;
        this.clock = clock;
    }

    private static LateShaders.Late late(String name, Set<Block> blocks) {
        return new LateShaders.Late(ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID, name), blocks);
    }

    @Override
    public boolean ready(boolean rich) {
        return LateShaders.PROGRAMS.ready(rich ? ALL : PLAIN);
    }

    @Override
    public boolean refused() {
        return LateShaders.PROGRAMS.refused(PLAIN);
    }

    @Override
    public void draw(Frame frame, DepthGpu.Pass pass, HazeBlock.Beams beams, int spacing) {
        RenderTarget target = frame.target();
        if (!lights.ready(frame) || !depths.fits(target, spacing, lights.momentBound())
            || !sum.fits(target, spacing, lights.momentBound())) {
            throw new IllegalStateException("a framebuffer is incomplete");
        }
        ShaderInstance nearest = LateShaders.shader(DEPTHS);
        ShaderInstance plain = beams.plain() > 0 ? beam(BEAM, pass) : null;
        ShaderInstance rich = beams.rich() > 0 ? beam(RICH_BEAM, pass) : null;
        ShaderInstance picture = LateShaders.shader(PICTURE);
        for (ShaderInstance reads : new ShaderInstance[] {nearest, picture}) {
            reads.setSampler(ShaderContract.DEPTH_SAMPLER, lights.beamDepth(frame, false));
            reads.setSampler(ShaderContract.DEPTH_BEFORE_SAMPLER, lights.beamDepth(frame, true));
        }
        picture.setSampler(ShaderContract.HAZE_DEPTH_SAMPLER, depths.texture());
        picture.setSampler(ShaderContract.HAZE_SAMPLER, sum.texture());
        lights.bindBuffers(LightShaders.HAZE_BLOCKS);
        int x = GlStateManager.Viewport.x();
        int y = GlStateManager.Viewport.y();
        int width = GlStateManager.Viewport.width();
        int height = GlStateManager.Viewport.height();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        try {
            begin(depths);
            quads(nearest, QUADS_ALONE, HazeBlock.DEPTHS_QUAD, 1, null);
            begin(sum);
            quads(plain, LightShaders.HAZE_BLOCKS, HazeBlock.FIRST_BEAM, beams.plain(), GlStateManager.DestFactor.ONE);
            quads(rich, LightShaders.HAZE_BLOCKS, HazeBlock.FIRST_BEAM + beams.plain(), beams.rich(),
                GlStateManager.DestFactor.ONE);
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, lights.lightTarget());
            RenderSystem.viewport(0, 0, target.width, target.height);
            RenderSystem.colorMask(true, true, true, false);
            quads(picture, QUADS_ALONE, HazeBlock.PICTURE_QUAD, 1, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR);
        } finally {
            DepthLightRenderer.restoreAfterDraw(false);
            RenderSystem.viewport(x, y, width, height);
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, lights.momentBound());
        }
    }

    /** Binds a target to be drawn into, all four channels, cleared. */
    private static void begin(HalfLightTarget target) {
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, target.framebuffer());
        RenderSystem.viewport(0, 0, target.width(), target.height());
        RenderSystem.colorMask(true, true, true, true);
        GL30.glClearBufferfv(GL11.GL_COLOR, 0, NONE);
    }

    /** A shader of the beams', given what it reads and the level's fog. */
    private ShaderInstance beam(LateShaders.Late late, DepthGpu.Pass pass) {
        ShaderInstance shader = LateShaders.shader(late);
        shader.setSampler(ShaderContract.HAZE_DEPTH_SAMPLER, depths.texture());
        shader.setSampler(ShaderContract.VOLUME_SAMPLER, DepthLightRenderer.id(pass.volumes()));
        shader.setSampler(ShaderContract.MASK_SAMPLER, lights.masks(pass));
        lights.setLevelFog(shader);
        return shader;
    }

    /** Draws so many of the block's quads by a shader; none for 0. */
    private void quads(ShaderInstance shader, Set<Block> blocks, int first, int count, GlStateManager.DestFactor onto) {
        if (count > 0 && LightShaders.bindBlocks(shader, blocks)) {
            shader.PROJECTION_MATRIX.set(RenderSystem.getProjectionMatrix());
            lights.drawVertices(shader, first * DepthLightRenderer.QUAD_VERTICES,
                count * DepthLightRenderer.QUAD_VERTICES, onto);
        }
    }

    @Override
    public PassClock clock() {
        return clock;
    }

    @Override
    public void release() {
        depths.release();
        sum.release();
    }
}

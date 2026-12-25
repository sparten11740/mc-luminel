package dev.luminel.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

/**
 * A target as coarse as a pass keeps its pixels on 1.21.1, the main target's size over their spacing, rounded up:
 * RGBA16F, as what is kept runs past 1, read texel by texel with a depth for marks beside it, or without one read
 * between its texels.
 */
final class HalfLightTarget {
    private final boolean marked;
    private int texture;
    private int marks;
    private int framebuffer;
    private int width;
    private int height;
    /** Whether the framebuffer is complete, checked as it is made. */
    private boolean complete;

    HalfLightTarget(boolean marked) {
        this.marked = marked;
    }

    /** Makes it as its size changes, {@code bound} bound again after: whether it can be drawn into. */
    boolean fits(RenderTarget target, int spacing, int bound) {
        int across = LightDetail.kept(target.width, spacing);
        int down = LightDetail.kept(target.height, spacing);
        if (framebuffer == 0 || across != width || down != height) {
            release();
            width = across;
            height = down;
            make();
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
        }
        return complete;
    }

    private void make() {
        int filter = marked ? GL11.GL_NEAREST : GL11.GL_LINEAR;
        texture = TextureUtil.generateTextureId();
        GlStateManager._bindTexture(texture);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, filter);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, filter);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, width, height, 0, GL11.GL_RGBA,
            GL11.GL_FLOAT, null);
        GlStateManager._bindTexture(0);
        marks = marked ? DepthLightRenderer.marksTexture(width, height) : 0;
        framebuffer = GlStateManager.glGenFramebuffers();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
            texture, 0);
        if (marked) {
            GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D,
                marks, 0);
        }
        complete = DepthLightRenderer.complete();
    }

    /** Whether it was made and cannot be drawn into. */
    boolean refused() {
        return framebuffer != 0 && !complete;
    }

    int texture() {
        return texture;
    }

    int framebuffer() {
        return framebuffer;
    }

    int width() {
        return width;
    }

    int height() {
        return height;
    }

    /** Frees it, made again when next asked for. */
    void release() {
        if (framebuffer != 0) {
            GlStateManager._glDeleteFramebuffers(framebuffer);
            TextureUtil.releaseTextureId(texture);
            if (marked) {
                TextureUtil.releaseTextureId(marks);
            }
            framebuffer = 0;
            texture = 0;
            marks = 0;
        }
    }
}

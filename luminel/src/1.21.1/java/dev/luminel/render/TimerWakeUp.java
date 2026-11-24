package dev.luminel.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * Has a settled GPU clear one pixel before the pass the {@link GlPassTimer} times, so the pass is not charged for its
 * waking; the clear colour is left as the game set it and the bound framebuffer restored.
 */
final class TimerWakeUp implements Runnable {
    /** The one-pixel framebuffer cleared; 0 until first woken. */
    private int framebuffer;

    @Override
    public void run() {
        if (framebuffer == 0) {
            framebuffer = target();
        }
        int bound = GlStateManager.getBoundFramebuffer();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        GlStateManager._clear(GL11.GL_COLOR_BUFFER_BIT, false);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
    }

    /** A framebuffer holding a texture of one pixel. */
    private static int target() {
        int pixel = TextureUtil.generateTextureId();
        GlStateManager._bindTexture(pixel);
        GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, 1, 1, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE,
            null);
        GlStateManager._bindTexture(0);
        int target = GlStateManager.glGenFramebuffers();
        int bound = GlStateManager.getBoundFramebuffer();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, target);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
            pixel, 0);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
        return target;
    }
}

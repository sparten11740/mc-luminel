package dev.luminel.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

/**
 * The GPU's facts ({@link GpuFacts}) on 1.21.1, in plain OpenGL: its subpixel bits, and the size and type its driver
 * keeps the main depth in.
 */
final class DeviceFacts {
    private DeviceFacts() {
    }

    /**
     * Read on the render thread from the target the level is drawn into, once a session, as each question makes the CPU
     * wait for NVIDIA's threaded driver.
     */
    static GpuFacts read(RenderTarget main) {
        GlStateManager._bindTexture(main.getDepthTextureId());
        int bits = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL14.GL_TEXTURE_DEPTH_SIZE);
        boolean floating = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL30.GL_TEXTURE_DEPTH_TYPE)
            == GL11.GL_FLOAT;
        GlStateManager._bindTexture(0);
        return GpuFacts.read(GL11.glGetInteger(GL11.GL_SUBPIXEL_BITS), GpuFacts.depthFormat(bits, floating));
    }
}

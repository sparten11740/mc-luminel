package dev.luminel.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.textures.GpuTexture;
import org.lwjgl.opengl.GL11;
//? if <26.2 {
import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.opengl.GlTexture;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
//?} else {
/*import com.mojang.blaze3d.systems.RenderSystem;
*///?}

/**
 * The GPU's facts ({@link GpuFacts}) on the game's GPU API from 1.21.11: OpenGL's subpixel bits, and the size and type
 * its driver keeps the main depth in, or the depth's format as the game names it where the texture is not OpenGL's
 * own, as from 26.2 or wrapped by NeoForge's validation in a dev run; from 26.2 the bits only on OpenGL's device, as
 * Vulkan's has no context to ask.
 */
final class DeviceFacts {
    private DeviceFacts() {
    }

    /** Read on the render thread from the target the level is drawn into, once a session. */
    static GpuFacts read(RenderTarget main) {
        GpuTexture depth = main.getDepthTexture();
        String format = depth == null ? "unknown" : "format " + depth.getFormat();
        //? if <26.2 {
        if (depth instanceof GlTexture held) {
            GlStateManager._bindTexture(held.glId());
            int bits = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL14.GL_TEXTURE_DEPTH_SIZE);
            int type = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL30.GL_TEXTURE_DEPTH_TYPE);
            GlStateManager._bindTexture(0);
            format = GpuFacts.depthFormat(bits, type == GL11.GL_FLOAT);
        }
        return GpuFacts.read(GlStateManager._getInteger(GL11.GL_SUBPIXEL_BITS), format);
        //?} else {
        /*if (!DepthLightRenderer.OPEN_GL.equals(RenderSystem.getDevice().getDeviceInfo().backendName())) {
            return GpuFacts.assumed(format);
        }
        return GpuFacts.read(GL11.glGetInteger(GL11.GL_SUBPIXEL_BITS), format);
        *///?}
    }
}

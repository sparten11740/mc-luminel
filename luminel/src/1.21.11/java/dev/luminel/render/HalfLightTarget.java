package dev.luminel.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
//? if <26.2 {
import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.opengl.GlTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import java.nio.ByteBuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
//?}

/**
 * The target a pass shading every 2nd, 3rd or 4th pixel of every such row ({@link LightDetail}) keeps them in, the main
 * target's size over that spacing, rounded up: RGBA16F, as the light a kept pixel adds over its picture runs past 1 and
 * below 0 and its alpha holds a code up to 512. The GPU API names that format from 26.2; before, OpenGL, its one device
 * then, makes the texture and hands it to the API as one of its own, which reads no format of a texture it only draws
 * into and samples. Beside it, the depth a frame split by distance marks its kept pixels in.
 */
final class HalfLightTarget {
    private static final String LABEL = "Luminel half light";
    /** The target is drawn into by one pass and sampled by the next. */
    private static final int USAGE = GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING;

    private GpuTexture texture;
    private GpuTextureView view;
    /** The marks, in the main depth's format, made as first asked for and closed with the target. */
    private GpuTexture marks;
    private GpuTextureView marksView;

    /** The target for that one's pixels kept so far apart, made again as either changes or its depth's format does. */
    GpuTextureView view(RenderTarget target, int spacing) {
        int width = LightDetail.kept(target.width, spacing);
        int height = LightDetail.kept(target.height, spacing);
        if (texture == null || texture.getWidth(0) != width || texture.getHeight(0) != height
            || marks != null && marks.getFormat() != target.getDepthTexture().getFormat()) {
            close();
            make(width, height);
        }
        return view;
    }

    /**
     * The marks beside the target last made for that one, never made again while the target lives: its view keeps the
     * framebuffer of each depth it was drawn against by its GL name, which marks made later may be given again.
     */
    GpuTextureView marks(RenderTarget target) {
        if (marks == null) {
            GpuDevice device = RenderSystem.getDevice();
            marks = device.createTexture(() -> LABEL + " marks", GpuTexture.USAGE_RENDER_ATTACHMENT,
                target.getDepthTexture().getFormat(), texture.getWidth(0), texture.getHeight(0), 1, 1);
            marksView = device.createTextureView(marks);
        }
        return marksView;
    }

    //? if <26.2 {
    /** Made as the game's OpenGL device makes a texture, but RGBA16F. */
    private void make(int width, int height) {
        int id = GlStateManager._genTexture();
        GlStateManager._bindTexture(id);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MIN_LOD, 0);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LOD, 0);
        GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, width, height, 0, GL11.GL_RGBA,
            GL11.GL_FLOAT, (ByteBuffer) null);
        GlTexture made = new OwnTexture(id, width, height);
        texture = made;
        view = new OwnView(made);
    }

    /**
     * OpenGL's texture as the API holds it, named RGBA8 for want of RGBA16F, and freed by it. It must never be copied,
     * read back or handed to {@code copyTextureTo*}, which trust that name and would take half its bytes as 8-bit ones.
     */
    private static final class OwnTexture extends GlTexture {
        OwnTexture(int id, int width, int height) {
            super(USAGE, LABEL, TextureFormat.RGBA8, width, height, 1, 1, id);
        }
    }

    /** Its view, made here, as a device wrapping the game's to check its calls refuses a texture it did not make. */
    private static final class OwnView extends GlTextureView {
        OwnView(GlTexture texture) {
            super(texture, 0, 1);
        }
    }
    //?} else {
    /*private void make(int width, int height) {
        GpuDevice device = RenderSystem.getDevice();
        texture = device.createTexture(() -> LABEL, USAGE, LightPipelines.HALF_FORMAT, width, height, 1, 1);
        view = device.createTextureView(texture);
    }
    *///?}

    /** Frees the target and its marks, made again when next drawn into. */
    void close() {
        if (marksView != null) {
            marksView.close();
            marks.close();
            marksView = null;
            marks = null;
        }
        if (view != null) {
            view.close();
            view = null;
        }
        if (texture != null) {
            texture.close();
            texture = null;
        }
    }
}

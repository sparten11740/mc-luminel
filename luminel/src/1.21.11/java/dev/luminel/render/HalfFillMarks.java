package dev.luminel.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;

/**
 * The depth in which the pass putting a first pass at half the resolution together marks the pixels it leaves to be
 * shaded whole, of the main target's size and its depth's format, and the main colour as both passes draw into it
 * beside them: a view of Luminel's own, closed with the marks, as 1.21.11's views keep the framebuffer of each depth
 * they were drawn against by its GL name, which marks made later may be given again.
 */
final class HalfFillMarks {
    /** The marks are drawn into by the one pass and tested against by the other, never sampled. */
    private static final int USAGE = GpuTexture.USAGE_RENDER_ATTACHMENT;

    private GpuTexture texture;
    private GpuTextureView view;
    private GpuTextureView colour;

    /** The marks for that target, made again with the view of its colour as its size or its depth's format changes. */
    GpuTextureView marks(RenderTarget target) {
        GpuTexture depth = target.getDepthTexture();
        if (texture == null || texture.getWidth(0) != target.width || texture.getHeight(0) != target.height
            || texture.getFormat() != depth.getFormat()) {
            close();
            GpuDevice device = RenderSystem.getDevice();
            texture = device.createTexture(() -> "Luminel half fill marks", USAGE, depth.getFormat(), target.width,
                target.height, 1, 1);
            view = device.createTextureView(texture);
        }
        return view;
    }

    /**
     * The view of the target's colour drawn into against the marks, made again for another texture and with the marks,
     * which are readied first, as making them again closes it.
     */
    GpuTextureView colour(RenderTarget target) {
        marks(target);
        if (colour == null || colour.texture() != target.getColorTexture()) {
            closeColour();
            colour = RenderSystem.getDevice().createTextureView(target.getColorTexture());
        }
        return colour;
    }

    private void closeColour() {
        if (colour != null) {
            colour.close();
            colour = null;
        }
    }

    /** Frees the marks and the view drawn against them, made again when next drawn. */
    void close() {
        closeColour();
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

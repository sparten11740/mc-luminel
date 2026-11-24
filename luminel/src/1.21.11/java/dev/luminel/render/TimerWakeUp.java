package dev.luminel.render;

//? if <26.2 {
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;

/**
 * Has a settled GPU clear one pixel before the pass the {@link GlPassTimer} times, so the pass is not charged for its
 * waking.
 */
final class TimerWakeUp implements Runnable {
    /** The pixel's usage; from 26.1 the command encoder clears only a texture it may copy into. */
    private static final int USAGE = GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_DST;

    /** The one-pixel texture cleared; null until first woken. */
    private GpuTexture pixel;

    @Override
    public void run() {
        if (pixel == null) {
            pixel = RenderSystem.getDevice().createTexture(() -> "Luminel timer wake-up", USAGE, TextureFormat.RGBA8, 1,
                1, 1, 1);
        }
        RenderSystem.getDevice().createCommandEncoder().clearColorTexture(pixel, 0);
    }
}
//?}

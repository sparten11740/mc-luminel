package dev.luminel.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;

/**
 * The texture {@code luminel:lights} on 26.3 (docs/shader-packs.md), as on 1.21.11 through the GPU API under
 * {@code com.mojang.renderpearl}: an RGBA8 texture registered in the game's texture manager the first time it is
 * filled, which Iris looks it up in each time a shader pack naming it binds it, and written whole each frame. Sampled
 * with nearest filtering and one mip level, so that a pack's {@code texelFetch} reads each word as it was written.
 */
public final class RegisteredLightsTexture extends AbstractTexture implements LightsTexture {
    /** The texture's name in the game's texture manager, by which a pack's properties name it. */
    private static final Identifier NAME = Identifier.fromNamespaceAndPath(ShaderPackLights.TEXTURE_NAMESPACE,
        ShaderPackLights.TEXTURE_PATH);
    /** The usage of the texture: one a pack samples, which the CPU writes into. */
    private static final int USAGE = GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST;

    @Override
    public void upload(ByteBuffer contents) {
        GpuDevice device = RenderSystem.getDevice();
        if (texture == null) {
            texture = device.createTexture(() -> "Luminel lights", USAGE, GpuFormat.RGBA8_UNORM,
                ShaderPackLights.WIDTH, ShaderPackLights.HEIGHT, 1, 1);
            textureView = device.createTextureView(texture);
            sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            Minecraft.getInstance().getTextureManager().register(NAME, this);
        }
        device.createCommandEncoder().writeToTexture(texture, contents, 0, 0, 0, 0, ShaderPackLights.WIDTH,
            ShaderPackLights.HEIGHT);
    }
}

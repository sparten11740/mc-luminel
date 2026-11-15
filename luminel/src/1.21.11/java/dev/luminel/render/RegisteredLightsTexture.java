package dev.luminel.render;

import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
//? if <26.2 {
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.textures.TextureFormat;
//?} else
/*import com.mojang.blaze3d.GpuFormat;*/

/**
 * The texture {@code luminel:lights} on 1.21.11, 26.1 and 26.2 (docs/shader-packs.md): an RGBA8 texture of the GPU
 * API, registered in the game's texture manager the first time it is filled, which Iris looks it up in each time a
 * shader pack naming it binds it, and written whole each frame. Sampled with nearest filtering and one mip level, so
 * that a pack's {@code texelFetch} reads each word as it was written.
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
            //? if <26.2 {
            texture = device.createTexture(() -> "Luminel lights", USAGE, TextureFormat.RGBA8, ShaderPackLights.WIDTH,
                ShaderPackLights.HEIGHT, 1, 1);
            //?} else {
            /*texture = device.createTexture(() -> "Luminel lights", USAGE, GpuFormat.RGBA8_UNORM,
                ShaderPackLights.WIDTH, ShaderPackLights.HEIGHT, 1, 1);
            *///?}
            textureView = device.createTextureView(texture);
            sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            Minecraft.getInstance().getTextureManager().register(NAME, this);
        }
        //? if <26.2 {
        device.createCommandEncoder().writeToTexture(texture, contents, NativeImage.Format.RGBA, 0, 0, 0, 0,
            ShaderPackLights.WIDTH, ShaderPackLights.HEIGHT);
        //?} else {
        /*device.createCommandEncoder().writeToTexture(texture, contents, 0, 0, 0, 0, ShaderPackLights.WIDTH,
            ShaderPackLights.HEIGHT);
        *///?}
    }
}

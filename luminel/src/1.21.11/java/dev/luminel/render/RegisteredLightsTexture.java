package dev.luminel.render;

import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import dev.luminel.compat.Iris;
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
 * The texture {@code luminel:lights} (docs/shader-packs.md) on the game's GPU API, registered in the game's texture
 * manager, where Iris finds it, as it is first filled, then written whole each frame. Nearest filtering and one mip
 * level, so a pack's {@code texelFetch} reads each word as written.
 */
//? if >=26.4 {
/*public final class RegisteredLightsTexture implements LightsTexture {
    private GpuTexture texture;
*///?} else
public final class RegisteredLightsTexture extends AbstractTexture implements LightsTexture {
    /** The texture's name in the game's texture manager, by which a pack's properties name it. */
    private static final Identifier NAME = Identifier.fromNamespaceAndPath(Iris.TEXTURE_NAMESPACE, Iris.TEXTURE_PATH);
    /** The usage of the texture: one a pack samples, which the CPU writes into. */
    private static final int USAGE = GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST;

    @Override
    public void upload(ByteBuffer contents) {
        GpuDevice device = RenderSystem.getDevice();
        //? if >=26.4 {
        /*if (texture == null || texture.isClosed()) {
        *///?} else
        if (texture == null) {
            //? if <26.2 {
            texture = device.createTexture(() -> "Luminel lights", USAGE, TextureFormat.RGBA8, ShaderPackLights.WIDTH,
                ShaderPackLights.HEIGHT, 1, 1);
            //?} else {
            /*texture = device.createTexture(() -> "Luminel lights", USAGE, GpuFormat.RGBA8_UNORM,
                ShaderPackLights.WIDTH, ShaderPackLights.HEIGHT, 1, 1);
            *///?}
            //? if >=26.4 {
            /*var resources = new net.minecraft.client.renderer.texture.TextureResources(texture,
                device.createTextureView(texture), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            Minecraft.getInstance().getTextureManager().registerProvider(NAME, new TextureEntries.Owned(resources));
            *///?} else {
            textureView = device.createTextureView(texture);
            sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            Minecraft.getInstance().getTextureManager().register(NAME, this);
            //?}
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

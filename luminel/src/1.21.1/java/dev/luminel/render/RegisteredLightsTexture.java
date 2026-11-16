package dev.luminel.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import dev.luminel.compat.Iris;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryUtil;

/**
 * The texture {@code luminel:lights} on 1.21.1 (docs/shader-packs.md), which predates the render pipeline API: an
 * OpenGL texture of its own, RGBA8 with one mip level, made and registered in the game's texture manager the first
 * time it is filled, which Iris looks it up in each time a shader pack naming it binds it, and written whole each
 * frame by hand, so that a pack's {@code texelFetch} reads each word as it was written.
 */
public final class RegisteredLightsTexture extends AbstractTexture implements LightsTexture {
    /** The texture's name in the game's texture manager, by which a pack's properties name it. */
    private static final ResourceLocation NAME =
        ResourceLocation.fromNamespaceAndPath(Iris.TEXTURE_NAMESPACE, Iris.TEXTURE_PATH);
    /** How rows are packed in what is written: tightly, four bytes a texel, which leaves them aligned to four. */
    private static final int ROW_ALIGNMENT = 4;

    private boolean made;

    /** Loads nothing: the texture holds what each frame writes, not a resource. */
    @Override
    public void load(ResourceManager resources) {
    }

    @Override
    public void upload(ByteBuffer contents) {
        if (!made) {
            TextureUtil.prepareImage(getId(), ShaderPackLights.WIDTH, ShaderPackLights.HEIGHT);
            Minecraft.getInstance().getTextureManager().register(NAME, this);
            made = true;
        }
        bind();
        GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, ROW_ALIGNMENT);
        GlStateManager._texSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, ShaderPackLights.WIDTH, ShaderPackLights.HEIGHT,
            GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, MemoryUtil.memAddress(contents));
    }
}

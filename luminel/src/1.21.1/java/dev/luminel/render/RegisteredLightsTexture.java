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
 * The texture {@code luminel:lights} (docs/shader-packs.md) as a plain OpenGL texture, RGBA8 with one mip level,
 * registered in the game's texture manager, where Iris finds it, as it is first filled, then written whole each frame.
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

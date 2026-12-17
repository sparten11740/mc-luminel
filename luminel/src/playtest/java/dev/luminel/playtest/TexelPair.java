package dev.luminel.playtest;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
//? if >=26.4 {
/*import dev.luminel.render.TextureEntries;
import net.minecraft.client.renderer.texture.TextureResources;
*///?} else
import net.minecraft.client.renderer.texture.DynamicTexture;
//? if >=1.21.11 {
import net.minecraft.resources.Identifier;
//?} else
/*import net.minecraft.resources.ResourceLocation;*/

/**
 * A play tests' texture of two texels side by side, as a mod makes its own at run time: a DynamicTexture registered
 * with the game's texture manager under the play tests' own id as it is first asked for.
 */
final class TexelPair {
    /** Green on the left, blue on the right; texels are 0xAABBGGRR. */
    static final TexelPair GREEN_BLUE = new TexelPair("luminel:playtest/texel_pair", 0xFF00FF00, 0xFFFF0000);
    /** White on the left, on the right a clear texel stored black, as many a texture's clear ones are. */
    static final TexelPair WHITE_CLEAR = new TexelPair("luminel:playtest/texel_clear", 0xFFFFFFFF, 0);

    private final String id;
    private final int left;
    private final int right;
    private boolean registered;

    private TexelPair(String id, int left, int right) {
        this.id = id;
        this.left = left;
        this.right = right;
    }

    /** Its id, registering it first unless it is. */
    String id() {
        if (!registered) {
            NativeImage texels = new NativeImage(2, 1, false);
            //? if >=1.21.11 {
            texels.setPixelABGR(0, 0, left);
            texels.setPixelABGR(1, 0, right);
            //? if >=26.4 {
            /*try (texels) {
                Minecraft.getInstance().getTextureManager().registerProvider(Identifier.parse(id),
                    new TextureEntries.Owned(TextureResources.from2dImage(() -> id, texels)));
            }
            *///?} else {
            Minecraft.getInstance().getTextureManager().register(Identifier.parse(id),
                new DynamicTexture(() -> id, texels));
            //?}
            //?} else {
            /*texels.setPixelRGBA(0, 0, left);
            texels.setPixelRGBA(1, 0, right);
            Minecraft.getInstance().getTextureManager().register(ResourceLocation.parse(id),
                new DynamicTexture(texels));
            *///?}
            registered = true;
        }
        return id;
    }
}

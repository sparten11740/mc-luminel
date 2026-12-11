package dev.luminel.platform.neoforge.mixin;

import dev.luminel.render.RegisteredTextures;
import java.util.Map;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
//? if >=1.21.11 {
import net.minecraft.resources.Identifier;
//?} else
/*import net.minecraft.resources.ResourceLocation;*/

/**
 * Opens the game's texture manager to {@link RegisteredTextures}, so mods' quads find a texture registered under an id
 * without the manager loading it. Not required: without it they find only what resource packs hold.
 */
@Mixin(TextureManager.class)
abstract class TextureManagerMixin implements RegisteredTextures {
    @Shadow
    @Final
    private Map<?, AbstractTexture> byPath;

    @Override
    //? if >=1.21.11 {
    public AbstractTexture luminel$registered(Identifier id) {
    //?} else
    /*public AbstractTexture luminel$registered(ResourceLocation id) {*/
        return byPath.get(id);
    }
}

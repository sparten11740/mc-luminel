package dev.luminel.render;

import net.minecraft.client.renderer.texture.AbstractTexture;
//? if >=1.21.11 {
import net.minecraft.resources.Identifier;
//?} else
/*import net.minecraft.resources.ResourceLocation;*/

/**
 * The game's texture manager as a mixin opens it: what it holds under an id, read without loading anything. Its own
 * lookup loads an id it lacks and holds the checkerboard there when that fails.
 */
public interface RegisteredTextures {
    /** The texture held under that id, or null. */
    //? if >=1.21.11 {
    AbstractTexture luminel$registered(Identifier id);
    //?} else
    /*AbstractTexture luminel$registered(ResourceLocation id);*/
}

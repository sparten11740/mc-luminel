package dev.luminel.platform.shared.mixin;

import dev.luminel.render.TextureEntries;
import net.minecraft.client.renderer.texture.TextureProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The provider distinguishes pack textures from those registered by mods. */
@Mixin(targets = "net.minecraft.client.renderer.texture.TextureManager$Entry")
abstract class TextureEntryMixin implements TextureEntries.Entry {
    @Override
    @Accessor("provider")
    public abstract TextureProvider<?, ?> luminel$provider();

    @Inject(method = "close", at = @At("TAIL"))
    private void luminel$release(CallbackInfo callback) {
        if (luminel$provider() instanceof TextureEntries.Owned owned) {
            owned.close();
        }
    }
}

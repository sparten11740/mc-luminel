package dev.luminel.render;

import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureProvider;
import net.minecraft.client.renderer.texture.TextureProvider2d;
import net.minecraft.client.renderer.texture.TextureProviderMipped2d;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

/** 26.4 holds providers in the manager and resolves each handle lazily, even after a reload. */
public final class TextureEntries {
    private TextureEntries() {
    }

    /** The part of a texture manager entry that tells a pack texture from a mod's. */
    public interface Entry {
        TextureProvider<?, ?> luminel$provider();
    }

    /** QuadTextures checks that the pack file still exists before asking the manager for its handle. */
    public static TextureHandle registered(TextureManager manager, Object value, Identifier id) {
        if (!(value instanceof Entry entry)) {
            return null;
        }
        var provider = entry.luminel$provider();
        return provider == TextureProvider2d.INSTANCE || provider instanceof TextureProviderMipped2d
            ? null : manager.getTexture(id);
    }

    /** Keep our GPU resources through reloads and release them when the entry itself is removed. */
    public static final class Owned extends ExternalTextureProvider implements AutoCloseable {
        private final TextureResources resources;

        public Owned(TextureResources resources) {
            super(resources);
            this.resources = resources;
        }

        @Override
        public void close() {
            resources.close();
        }
    }
}

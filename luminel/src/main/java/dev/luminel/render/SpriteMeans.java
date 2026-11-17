package dev.luminel.render;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.server.packs.resources.Resource;

/**
 * The mean of each block sprite's pixels ({@link FaceColours#mean}), read once from its texture's file and forgotten
 * as the game loads its models again, for the surfaces' colours ({@link SurfaceColours}) and glass's tints
 * ({@link GlassTints}) alike.
 */
final class SpriteMeans {
    /** What a sprite whose pixels cannot be read is kept as. */
    static final float[] UNREADABLE = new float[0];

    private final Map<TextureAtlasSprite, float[]> means = new IdentityHashMap<>();
    /** The game's models when the means were read ({@link BlockSurfaces#models}), and how often they have changed. */
    private Object models;
    private int reloads;

    /**
     * How often the game has loaded its models again, forgetting every mean as it finds it has: those keeping what
     * they worked out from the means compare it with their own count.
     */
    int reloads() {
        Object now = BlockSurfaces.models();
        if (models != null && now != models) {
            means.clear();
            reloads++;
        }
        models = now;
        return reloads;
    }

    /** A sprite's mean, or {@link #UNREADABLE}. */
    float[] of(TextureAtlasSprite sprite) {
        return means.computeIfAbsent(sprite, SpriteMeans::read);
    }

    /**
     * A sprite's mean, from the pixels of its texture's file, every frame of an animated one; {@link #UNREADABLE} for
     * a sprite that comes from no such file or shows nothing.
     */
    private static float[] read(TextureAtlasSprite sprite) {
        var file = sprite.contents().name().withPath(path -> "textures/" + path + ".png");
        Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(file);
        if (resource.isEmpty()) {
            return UNREADABLE;
        }
        try (InputStream stream = resource.get().open(); NativeImage image = NativeImage.read(stream)) {
            float[] mean = FaceColours.mean(BlockSurfaces.pixels(image));
            return mean == null ? UNREADABLE : mean;
        } catch (IOException unreadable) {
            return UNREADABLE;
        }
    }
}

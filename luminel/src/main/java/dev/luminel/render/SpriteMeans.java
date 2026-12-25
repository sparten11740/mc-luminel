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
 * The mean of each block sprite's pixels ({@link FaceColors#mean}), read once from its texture's file and forgotten
 * as the game loads its models again, for the surfaces' colors ({@link SurfaceColors}) and glass's tints
 * ({@link GlassTints}) alike.
 */
final class SpriteMeans {
    /** What a sprite whose pixels cannot be read is kept as. */
    static final float[] UNREADABLE = new float[0];

    private final Map<TextureAtlasSprite, float[]> means = new IdentityHashMap<>();
    private final Reloads loads;
    private int reloads;

    SpriteMeans(Reloads loads) {
        this.loads = loads;
    }

    /** How often the game has loaded its resources again ({@link Reloads}), every mean forgotten as it has. */
    int reloads() {
        int now = loads.count();
        if (now != reloads) {
            means.clear();
            reloads = now;
        }
        return now;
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
            float[] mean = FaceColors.mean(BlockSurfaces.pixels(image));
            return mean == null ? UNREADABLE : mean;
        } catch (IOException unreadable) {
            return UNREADABLE;
        }
    }
}

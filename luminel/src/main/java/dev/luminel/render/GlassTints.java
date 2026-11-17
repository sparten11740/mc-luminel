package dev.luminel.render;

import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * How much of each channel of a light a block that tints it lets through ({@link Occluders#tints}), which the
 * visibility volumes multiply in where a ray crosses the block. It comes from the most opaque of the block's sprites:
 * its hue, turned to by twice its alpha, at its brightness as far as its alpha covers. Worked out once a state and
 * forgotten as the game loads its models again.
 */
final class GlassTints {
    /** A block letting light through untinted. */
    static final int NONE = 0;
    /** What a tint is marked with, 0xFFRRGGBB, so that none is {@link #NONE}. */
    private static final int MARK = 0xFF000000;
    /** How far a sprite's alpha turns light to its hue: by twice the alpha, held to 1. */
    private static final float SATURATION = 2F;
    private static final int CHANNEL = 0xFF;
    /** The place of the coverage, the share of a sprite's pixels that show, in a sprite's mean. */
    private static final int COVERAGE = 3;

    private final Map<BlockState, Integer> states = new IdentityHashMap<>();
    private final Map<TextureAtlasSprite, float[]> sprites = new IdentityHashMap<>();
    /** The game's models when the states were worked out ({@link BlockSurfaces#models}). */
    private Object models;

    /** The most opaque of a model's sprites, by its mean. */
    private final class MostOpaque implements SurfaceColours.Quads {
        private float[] mean;

        @Override
        public void quad(Direction facing, TextureAtlasSprite sprite, int tintIndex) {
            float[] found = sprites.computeIfAbsent(sprite, SurfaceColours::meanOf);
            if (found != SurfaceColours.UNREADABLE && (mean == null || found[COVERAGE] > mean[COVERAGE])) {
                mean = found;
            }
        }
    }

    /** Forgets every tint once the game has loaded its models again; asked once a frame. */
    void frame() {
        Object now = BlockSurfaces.models();
        if (now != models) {
            states.clear();
            sprites.clear();
            models = now;
        }
    }

    /** A block's tint, 0xFFRRGGBB, each channel the share of it let through, or {@link #NONE}. */
    int of(BlockState state) {
        if (!Occluders.tints(state) || Occluders.stopsLight(state)) {
            return NONE;
        }
        Integer known = states.get(state);
        if (known == null) {
            known = workedOut(state);
            states.put(state, known);
        }
        return known;
    }

    /** A state's tint from its model's sprites; none for a model that fails, another mod's, or shows nothing. */
    private int workedOut(BlockState state) {
        try {
            MostOpaque found = new MostOpaque();
            BlockSurfaces.quads(state, found);
            return found.mean == null ? NONE : tint(found.mean);
        } catch (RuntimeException failed) {
            return NONE;
        }
    }

    /**
     * The tint of glass of a sprite's mean colour and coverage ({@link FaceColours#mean}): its hue, full in its
     * brightest channel, mixed in by twice its alpha, times its brightness mixed in by its alpha, as the picture lays
     * it over what lies behind.
     */
    static int tint(float[] mean) {
        float brightest = Math.max(mean[0], Math.max(mean[1], mean[2]));
        float alpha = mean[COVERAGE];
        float toHue = Math.min(1F, alpha * SATURATION);
        float dimmed = 1F - alpha + brightest * alpha;
        int tint = MARK;
        for (int channel = 0; channel < 3; channel++) {
            float hue = brightest > 0 ? mean[channel] / brightest : 1F;
            float through = (1F - toHue + hue * toHue) * dimmed;
            tint |= Math.round(through * CHANNEL) << 8 * (2 - channel);
        }
        return tint;
    }
}

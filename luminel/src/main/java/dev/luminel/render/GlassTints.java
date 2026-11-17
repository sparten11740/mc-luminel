package dev.luminel.render;

import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * How much of each channel of a light a block that tints it lets through ({@link Occluders#tints}), which the
 * visibility volumes multiply in where a ray crosses the block. It comes from the most opaque of the block's sprites,
 * times the game's tint where the block stands for a sprite the game tints: its hue, turned to by twice its alpha, at
 * its brightness as far as its alpha covers. Glass letting nearly all of every channel through counts as clear.
 */
final class GlassTints {
    /** A block letting light through untinted. */
    static final int NONE = 0;
    /** What a tint is marked with, 0xFFRRGGBB, so that none is {@link #NONE}. */
    private static final int MARK = 0xFF000000;
    /** How far a sprite's alpha turns light to its hue: by twice the alpha, held to 1. */
    private static final float SATURATION = 2F;
    /** The least a channel's byte of a tint that counts as clear: every channel at least this lets all through. */
    private static final int CLEAR = 250;
    private static final int CHANNEL = 0xFF;
    /** The place of the coverage, the share of a sprite's pixels that show, in a sprite's mean. */
    private static final int COVERAGE = 3;
    /** A state of no glass, or of glass whose sprites cannot be read. */
    private static final Glass CLEAR_GLASS = new Glass(null, SurfaceColours.UNTINTED, NONE);

    private final SpriteMeans sprites;
    private final Map<BlockState, Glass> states = new IdentityHashMap<>();
    /** How often the game had loaded its models again when the states were worked out ({@link SpriteMeans}). */
    private int reloads;

    /** A state's glass: its most opaque sprite's mean and tint index, and its tint where the game sets none. */
    private record Glass(float[] mean, int tintIndex, int untinted) {
    }

    /** The most opaque of a model's sprites, by its mean, and the tint index of the quad showing it. */
    private final class MostOpaque implements SurfaceColours.Quads {
        private float[] mean;
        private int tintIndex = SurfaceColours.UNTINTED;

        @Override
        public void quad(Direction facing, TextureAtlasSprite sprite, int index) {
            float[] found = sprites.of(sprite);
            if (found != SpriteMeans.UNREADABLE && (mean == null || found[COVERAGE] > mean[COVERAGE])) {
                mean = found;
                tintIndex = index;
            }
        }
    }

    GlassTints(SpriteMeans sprites) {
        this.sprites = sprites;
    }

    /** Forgets every state's glass once the game has loaded its models again, asked once a frame; whether it had. */
    boolean frame() {
        int now = sprites.reloads();
        boolean reloaded = now != reloads;
        reloads = now;
        if (reloaded) {
            states.clear();
        }
        return reloaded;
    }

    /** A block's tint at a place, 0xFFRRGGBB, each channel the share of it let through, or {@link #NONE}. */
    int of(BlockState state, ClientLevel level, BlockPos pos) {
        if (!Occluders.tints(state) || Occluders.stopsLight(state)) {
            return NONE;
        }
        Glass glass = states.computeIfAbsent(state, this::workedOut);
        if (glass.tintIndex() == SurfaceColours.UNTINTED) {
            return glass.untinted();
        }
        int tint = BlockSurfaces.tint(state, level, pos, glass.tintIndex());
        return tint < 0 ? glass.untinted() : tint(glass.mean(), tint);
    }

    /** A state's glass from its model's sprites; clear for a model that fails, another mod's, or shows nothing. */
    private Glass workedOut(BlockState state) {
        try {
            MostOpaque found = new MostOpaque();
            BlockSurfaces.quads(state, found);
            return found.mean == null ? CLEAR_GLASS : new Glass(found.mean, found.tintIndex, tint(found.mean));
        } catch (RuntimeException failed) {
            return CLEAR_GLASS;
        }
    }

    /** The tint of glass of a sprite's mean under the game's tint, 0xRRGGBB, which multiplies its colour. */
    private static int tint(float[] mean, int tint) {
        float[] tinted = mean.clone();
        for (int channel = 0; channel < 3; channel++) {
            tinted[channel] *= (tint >> 8 * (2 - channel) & CHANNEL) / (float) CHANNEL;
        }
        return tint(tinted);
    }

    /**
     * The tint of glass of a sprite's mean colour and coverage ({@link FaceColours#mean}): its hue, full in its
     * brightest channel, mixed in by twice its alpha, times its brightness mixed in by its alpha, as the picture lays
     * it over what lies behind; {@link #NONE} where every channel comes to {@link #CLEAR} or more.
     */
    static int tint(float[] mean) {
        float brightest = Math.max(mean[0], Math.max(mean[1], mean[2]));
        float alpha = mean[COVERAGE];
        float toHue = Math.min(1F, alpha * SATURATION);
        float dimmed = 1F - alpha + brightest * alpha;
        int tint = MARK;
        int least = CHANNEL;
        for (int channel = 0; channel < 3; channel++) {
            float hue = brightest > 0 ? mean[channel] / brightest : 1F;
            int through = Math.round((1F - toHue + hue * toHue) * dimmed * CHANNEL);
            tint |= through << 8 * (2 - channel);
            least = Math.min(least, through);
        }
        return least >= CLEAR ? NONE : tint;
    }
}

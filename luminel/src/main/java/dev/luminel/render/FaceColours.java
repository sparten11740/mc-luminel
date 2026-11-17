package dev.luminel.render;

/**
 * The mean colour of each face of a block's model as the game draws it, and how much its texture varies round that
 * mean, gathered quad by quad from their sprites: a later quad lies over an earlier one by how much of its sprite is
 * opaque, as the grass block's overlay does, and what tinted quads give is kept apart, to be multiplied by the block's
 * tint where it stands. A face without quads takes the mean of the others.
 */
public final class FaceColours {
    /**
     * A sprite's mean as {@link #mean} gives it: red, green and blue, the share of its pixels that show, and its
     * contrast, the deviation of its pixels' brightest channels over their mean.
     */
    public static final int MEAN_LENGTH = 5;
    private static final int COVERAGE = 3;
    private static final int CONTRAST = 4;
    private static final int CHANNELS = 3;
    private static final int CHANNEL = 0xFF;
    /** A tint that changes nothing. */
    private static final int WHITE = 0xFFFFFF;

    /** What untinted and tinted quads give each face, three channels a face, and how much of each face they cover. */
    private final float[] plain = new float[SurfacePalette.FACES * CHANNELS];
    private final float[] tinted = new float[SurfacePalette.FACES * CHANNELS];
    private final float[] covered = new float[SurfacePalette.FACES];
    /** Each face's contrast, laid over as its colours are. */
    private final float[] contrast = new float[SurfacePalette.FACES];
    private boolean anyTinted;

    /**
     * The mean colour of a sprite's pixels, each 0xAARRGGBB, weighted by their alpha, each channel 0 to 1, the share
     * of the sprite they cover and their contrast; null for a sprite showing nothing.
     */
    public static float[] mean(int[] argb) {
        double[] sums = new double[MEAN_LENGTH];
        double brightest = 0;
        for (int pixel : argb) {
            int alpha = pixel >>> 24;
            int most = Math.max(pixel >> 16 & CHANNEL, Math.max(pixel >> 8 & CHANNEL, pixel & CHANNEL));
            sums[0] += (pixel >> 16 & CHANNEL) * alpha;
            sums[1] += (pixel >> 8 & CHANNEL) * alpha;
            sums[2] += (pixel & CHANNEL) * alpha;
            sums[COVERAGE] += alpha;
            sums[CONTRAST] += (double) most * most * alpha;
            brightest += most * alpha;
        }
        if (sums[COVERAGE] == 0) {
            return null;
        }
        double weight = sums[COVERAGE] * CHANNEL;
        double mean = brightest / sums[COVERAGE];
        double deviation = Math.sqrt(Math.max(sums[CONTRAST] / sums[COVERAGE] - mean * mean, 0));
        return new float[] {(float) (sums[0] / weight), (float) (sums[1] / weight), (float) (sums[2] / weight),
            (float) (sums[COVERAGE] / ((double) argb.length * CHANNEL)), mean == 0 ? 0F : (float) (deviation / mean)};
    }

    /** Lays a quad over a face, numbered as the game's directions: its sprite's mean, and whether the game tints it. */
    public void quad(int face, float[] sprite, boolean tint) {
        float over = sprite[COVERAGE];
        for (int channel = 0; channel < CHANNELS; channel++) {
            int at = face * CHANNELS + channel;
            plain[at] = plain[at] * (1 - over) + (tint ? 0 : sprite[channel] * over);
            tinted[at] = tinted[at] * (1 - over) + (tint ? sprite[channel] * over : 0);
        }
        covered[face] = covered[face] * (1 - over) + over;
        contrast[face] = contrast[face] * (1 - over) + sprite[CONTRAST] * over;
        anyTinted |= tint;
    }

    /** Whether no quad was laid, so the block has no colour to give. */
    public boolean none() {
        for (float share : covered) {
            if (share > 0) {
                return false;
            }
        }
        return true;
    }

    /** Whether a quad the game tints was laid, so the colours depend on where the block stands. */
    public boolean tinted() {
        return anyTinted;
    }

    /**
     * The six faces' colours into {@code into}, each 0xCCRRGGBB: the colour, with tinted quads multiplied by
     * {@code tint}, 0xRRGGBB, under the face's contrast as {@link SurfacePalette#contrastByte} packs it.
     */
    public void colours(int tint, int[] into) {
        float[] sum = new float[CHANNELS + 1];
        int faces = 0;
        for (int face = 0; face < SurfacePalette.FACES; face++) {
            if (covered[face] > 0) {
                faces++;
                float varies = contrast[face] / covered[face];
                sum[CHANNELS] += varies;
                into[face] = SurfacePalette.contrastByte(varies) << 24 | colour(face, tint, sum);
            }
        }
        int mean = SurfacePalette.contrastByte(sum[CHANNELS] / faces) << 24
            | packed(sum[0] / faces, sum[1] / faces, sum[2] / faces);
        for (int face = 0; face < SurfacePalette.FACES; face++) {
            if (covered[face] <= 0) {
                into[face] = mean;
            }
        }
    }

    /** The colours with no tint, as of a block the game tints nowhere. */
    public void colours(int[] into) {
        colours(WHITE, into);
    }

    /** A covered face's colour under a tint, its channels added to {@code sum}. */
    private int colour(int face, int tint, float[] sum) {
        float[] channels = new float[CHANNELS];
        for (int channel = 0; channel < CHANNELS; channel++) {
            int at = face * CHANNELS + channel;
            float tintShare = (tint >> 8 * (CHANNELS - 1 - channel) & CHANNEL) / (float) CHANNEL;
            channels[channel] = (plain[at] + tinted[at] * tintShare) / covered[face];
            sum[channel] += channels[channel];
        }
        return packed(channels[0], channels[1], channels[2]);
    }

    private static int packed(float red, float green, float blue) {
        return channel(red) << 16 | channel(green) << 8 | channel(blue);
    }

    private static int channel(float share) {
        return Math.max(0, Math.min(CHANNEL, Math.round(share * CHANNEL)));
    }
}

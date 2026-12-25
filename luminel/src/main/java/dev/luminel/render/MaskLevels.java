package dev.luminel.render;

/**
 * A mask's image as its slot in the masks' texture holds it at each mip level: scaled down to the slot, its colors
 * times their alpha, its last column and row repeated through the rest, so that no mip mixes in anything else.
 *
 * @param width  the image's size in texels as scaled
 * @param height likewise
 * @param texels each level's, a square halving from the slot's side to one, 0xRRGGBBAA
 * @param dark   whether no light passes anywhere
 */
record MaskLevels(int width, int height, int[][] texels, boolean dark) {
    /** The slot's side in texels, the longest side an image keeps, and its levels. */
    static final int SIDE = 256;
    static final int COUNT = Integer.numberOfTrailingZeros(SIDE) + 1;
    private static final int CHANNEL = 0xFF;
    private static final int OPAQUE = CHANNEL;

    /** An image's pixels, 0xAARRGGBB, rows from the top left. */
    record Pixels(int width, int height, int[] argb) {
    }

    /** Works an image out for its slot. */
    static MaskLevels of(Pixels pixels) {
        float scale = Math.min(1F, (float) SIDE / Math.max(pixels.width(), pixels.height()));
        int width = Math.max(1, Math.round(pixels.width() * scale));
        int height = Math.max(1, Math.round(pixels.height() * scale));
        int[] image = scaled(pixels, width, height);
        int[][] levels = new int[COUNT][];
        levels[0] = padded(image, width, height);
        for (int level = 1; level < COUNT; level++) {
            levels[level] = halved(levels[level - 1], SIDE >> level - 1);
        }
        return new MaskLevels(width, height, levels, dark(image));
    }

    private static boolean dark(int[] image) {
        for (int texel : image) {
            if (texel != OPAQUE) {
                return false;
            }
        }
        return true;
    }

    /** The image at that size, no larger than its own, each texel the mean of the pixels it covers. */
    private static int[] scaled(Pixels pixels, int width, int height) {
        double across = (double) pixels.width() / width;
        double down = (double) pixels.height() / height;
        int[] texels = new int[width * height];
        for (int at = 0; at < texels.length; at++) {
            texels[at] = covered(pixels, at % width * across, at / width * down, across, down);
        }
        return texels;
    }

    /** The mean of the pixels a rectangle covers, each channel times its alpha. */
    private static int covered(Pixels pixels, double left, double top, double wide, double high) {
        double red = 0;
        double green = 0;
        double blue = 0;
        for (int y = (int) top; y < top + high && y < pixels.height(); y++) {
            double row = share(y, top, top + high) / CHANNEL;
            for (int x = (int) left; x < left + wide && x < pixels.width(); x++) {
                int argb = pixels.argb()[y * pixels.width() + x];
                double weight = row * share(x, left, left + wide) * (argb >>> 24);
                red += (argb >> 16 & CHANNEL) * weight;
                green += (argb >> 8 & CHANNEL) * weight;
                blue += (argb & CHANNEL) * weight;
            }
        }
        return rounded(red) << 24 | rounded(green) << 16 | rounded(blue) << 8 | OPAQUE;
    }

    /** How much of a stretch the pixel at a place makes up. */
    private static double share(int at, double from, double end) {
        return (Math.min(at + 1, end) - Math.max(at, from)) / (end - from);
    }

    private static int rounded(double channel) {
        return Math.min((int) Math.round(channel), CHANNEL);
    }

    private static int[] padded(int[] image, int width, int height) {
        int[] slot = new int[SIDE * SIDE];
        for (int at = 0; at < slot.length; at++) {
            slot[at] = image[Math.min(at / SIDE, height - 1) * width + Math.min(at % SIDE, width - 1)];
        }
        return slot;
    }

    /** The next level of a square of that side: each texel the mean of four. */
    private static int[] halved(int[] texels, int side) {
        int half = side / 2;
        int[] next = new int[half * half];
        for (int at = 0; at < next.length; at++) {
            int corner = at / half * 2 * side + at % half * 2;
            next[at] = mean(texels[corner], texels[corner + 1], texels[corner + side], texels[corner + side + 1]);
        }
        return next;
    }

    private static int mean(int one, int two, int three, int four) {
        int mean = 0;
        for (int shift = 0; shift < Integer.SIZE; shift += Byte.SIZE) {
            int sum = (one >>> shift & CHANNEL) + (two >>> shift & CHANNEL) + (three >>> shift & CHANNEL)
                + (four >>> shift & CHANNEL);
            mean |= sum + 2 >> 2 << shift;
        }
        return mean;
    }
}

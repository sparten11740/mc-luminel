package dev.luminel.render;

/**
 * Whether our renderer shades a frame's lights at half the resolution, every other pixel of every other row, giving
 * each other pixel the light of those round it on its own surface: past about four million pixels, where a pixel is
 * too small to tell apart, or always or never as the play tests hold it.
 */
public enum HalfResolution {
    AUTO, ON, OFF;

    /** The pixels past which {@link #AUTO} shades at half the resolution: more than 2560 by 1440's, less than 4K's. */
    public static final long FROM_PIXELS = 4_000_000L;

    /** Whether a target of that size is shaded at half the resolution. */
    public boolean at(int width, int height) {
        return this == ON || this == AUTO && (long) width * height > FROM_PIXELS;
    }
}

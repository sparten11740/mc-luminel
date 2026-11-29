package dev.luminel.render;

/**
 * Whether our renderer shades a frame's lights at half the resolution, every other pixel of every other row, giving
 * each other pixel the light of those round it on its own surface, or shading it whole where none is: past about two
 * million pixels, where that changes a few pixels along edges from what full resolution draws, or always or never as
 * the play tests hold it.
 */
public enum HalfResolution {
    AUTO, ON, OFF;

    /** The pixels past which {@link #AUTO} shades at half the resolution: 1920 by 1080 does, 1680 by 1050 not. */
    public static final long FROM_PIXELS = 2_000_000L;

    /** Whether a target of that size is shaded at half the resolution. */
    public boolean at(int width, int height) {
        return this == ON || this == AUTO && (long) width * height > FROM_PIXELS;
    }
}

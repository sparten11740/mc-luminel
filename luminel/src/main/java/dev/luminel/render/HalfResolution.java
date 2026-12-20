package dev.luminel.render;

/**
 * Whether our renderer shades a frame's lights at half the resolution, every other pixel of every other row, giving
 * each other pixel the light of those round it on its own surface, or shading it whole where none is. {@link #AUTO},
 * the default, and {@link #ON} shade at half at every window size; {@link #OFF} shades at full.
 */
public enum HalfResolution {
    AUTO, ON, OFF;

    /** Whether the frames are shaded at half the resolution. */
    public boolean shadesHalf() {
        return this != OFF;
    }
}

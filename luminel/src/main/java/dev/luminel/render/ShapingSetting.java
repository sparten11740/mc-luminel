package dev.luminel.render;

/**
 * How our renderer shapes light on this client, read by the renderer each frame: the shaping mode, which the command
 * switches.
 */
public final class ShapingSetting {
    /** The mode the client starts in. */
    private static final Shaping DEFAULT = Shaping.ADDITIVE;

    private Shaping current = DEFAULT;

    public Shaping current() {
        return current;
    }

    public void set(Shaping shaping) {
        current = shaping;
    }
}

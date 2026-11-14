package dev.lightspike.render;

/** The shaping mode in use on this client, switched by the command and read by the renderer each frame. */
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

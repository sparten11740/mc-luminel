package dev.luminel.render;

/**
 * How our renderer shapes light on this client, read by the renderer each frame: the shaping mode, which the command
 * switches, and whether light on a strongly coloured surface takes on some of the surface's colour, the surface term,
 * which the player's settings start on or off and the command switches.
 */
public final class ShapingSetting {
    /** The mode the client starts in. */
    private static final Shaping DEFAULT = Shaping.ADDITIVE;

    private Shaping current = DEFAULT;
    private boolean surfaceColour;

    /** The setting as the client starts, the surface term on or off as the player's settings say. */
    public ShapingSetting(boolean surfaceColour) {
        this.surfaceColour = surfaceColour;
    }

    public Shaping current() {
        return current;
    }

    public void set(Shaping shaping) {
        current = shaping;
    }

    /**
     * Whether light on a strongly coloured surface takes on some of its colour, in the modes that take the surface term
     * ({@link Shaping#takesSurfaceColour}); it costs a copy of the colour target each frame lights are drawn.
     */
    public boolean surfaceColour() {
        return surfaceColour;
    }

    public void setSurfaceColour(boolean surfaceColour) {
        this.surfaceColour = surfaceColour;
    }

    /** Whether the surface term shapes the light this frame: switched on, in a mode that takes it. */
    public boolean surfaceColourNow() {
        return surfaceColour && current.takesSurfaceColour();
    }
}

package dev.luminel.api;

/**
 * How much a group's lights matter when more are placed than a backend can draw: lights are ranked by their group's
 * priority first, and only then by how much each adds to the picture, so a high-priority light is never dropped for a
 * normal one. A group is {@link #NORMAL} until set otherwise ({@link LightGroup#priority}).
 */
public enum LightPriority {
    /** Lights that may go first: decoration, far-off glow. */
    LOW,
    /** Most lights. */
    NORMAL,
    /** Lights that should stay: a player's own lamp, a light that shows something happening. */
    HIGH
}

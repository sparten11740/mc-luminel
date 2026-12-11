package dev.luminel.api;

/**
 * How much a group's lights matter when more are placed than a backend can draw: lights that may be in view rank first,
 * then by priority, then by how much each adds to the picture. Groups start {@link #NORMAL}
 * ({@link AbstractLightGroup#priority}).
 */
public enum LightPriority {
    /** Lights that may go first: decoration, far-off glow. */
    LOW,
    /** Most lights. */
    NORMAL,
    /** Lights that should stay: a player's own lamp, a light that shows something happening. */
    HIGH
}

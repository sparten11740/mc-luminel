package dev.luminel.api;

/**
 * How a group competes for places at the light cap. Lights in view come first, then higher priority, then greater
 * contribution to the picture. These three priorities are fixed for 1.x.
 */
public enum LightPriority {
    /** Decoration that can give way to other lights. */
    LOW,
    /** Default for new groups. */
    NORMAL,
    /** Important cues such as the player's own lamp. */
    HIGH
}

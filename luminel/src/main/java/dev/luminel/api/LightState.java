package dev.luminel.api;

/**
 * How a light fared in the last frame drawn, for logs and checks ({@link LightGroup#whyFor}): drawn, or the first
 * reason it was not. A frame's lights are chosen after the mods' renderers run, so asked from one it is a frame behind
 * {@link LightGroup#shownFor}, which a fallback is drawn by. More may come in any minor version, so a switch over it
 * keeps a default. From 0.1.0-alpha.24.
 */
public enum LightState {
    /** Chosen and shown, at the fade {@code shownFor} gives: fading in or whole. */
    DRAWN,
    /** Placed since the last frame drawn, which has yet to choose it or not. */
    NEW,
    /** Chosen, but held back until its first shadow is worked out, so it never shines through a wall. */
    WAITING_FOR_SHADOW,
    /** Left out for others: ranked below the most lights drawn, waiting for a place, or among its mod's farthest. */
    PAST_CAP,
    /** Placed where it cannot be drawn now: nothing draws, not its kind, its pose hides it, no ship, out of reach. */
    NOT_DRAWABLE,
    /** Taken away and waiting under its key for a set to continue it, {@code shownFor} giving its fade out. */
    WAITING_UNDER_KEY,
    /** None, as the client is in another level than the group's. */
    OTHER_LEVEL,
    /** No light for the key and none waiting: never set, gone, refused past its mod's most, or Luminel not started. */
    NONE
}

package dev.luminel.api;

/**
 * How a light fared in the last frame drawn, for logs, checks and a mod's own level of detail
 * ({@link LightGroup#state}, {@link KeyedLightGroup#state}, {@link LightHandle#state}): drawn, or the first reason it
 * was not. A frame's lights are chosen after the mods' renderers run, so asked from one it is a frame behind
 * {@code visibility}, which a fallback is drawn by. More may come in any minor version, so a switch over it keeps a
 * default.
 */
public enum LightState {
    /** Chosen and drawn, as visible as {@code visibility} says: fading in or whole. */
    DRAWN,
    /** Placed since the last frame drawn, which has yet to choose it or not. */
    NEW,
    /** Chosen, but held back until its first shadow is worked out, so it never shines through a wall. */
    WAITING_FOR_SHADOW,
    /** Chosen, but waiting a few ticks for a place while lights leaving fade out; it fades in once one is free. */
    WAITING_FOR_PLACE,
    /**
     * Left out for others: ranked below the most lights drawn, in sight or not, or among its mod's farthest. Each of
     * these answers this throughout the major version, so a mod may lower its detail by it once it lasts; a state
     * added later names only a case none here covers.
     */
    PAST_CAP,
    /**
     * Placed where it cannot be drawn now: nothing draws, not its kind, its pose hides it, no ship, a reach of 0, or
     * out of reach.
     */
    NOT_DRAWABLE,
    /** Taken away and waiting under its key for a set to continue it, {@code visibility} giving its fade out. */
    WAITING_UNDER_KEY,
    /** None, as the client is in another level than the group's. */
    OTHER_LEVEL,
    /**
     * No light at the index or for the key, and none waiting: never set, gone, refused past its mod's most, or Luminel
     * not started.
     */
    NONE
}

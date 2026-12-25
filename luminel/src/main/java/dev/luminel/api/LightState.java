package dev.luminel.api;

/**
 * The last frame's result for a light. Use it for diagnostics or to adjust detail. Mods render before Luminel
 * selects lights, so this result can lag behind visibility. Use {@link LightHandle#visibility()} or the
 * corresponding group query to fade a halo. Include a default branch for states added in later minor releases.
 */
public enum LightState {
    /** The light is visible, including while fading in. */
    DRAWN,
    /** Placed since the last frame and still waiting for its first selection. */
    NEW,
    /**
     * Selected, but waiting for its first shadow so it cannot shine through a wall. A spot light reaching past 32
     * blocks ({@link SpotLight#farReach}) keeps this state as long as there is no room for its shadows.
     */
    WAITING_FOR_SHADOW,
    /** Selected, but waiting for a slot while outgoing lights fade. The light fades in once a slot opens. */
    WAITING_FOR_PLACE,
    /**
     * Other lights ranked higher, or this light was among the owner's farthest. Both cases keep this state
     * throughout the major version. Check whether the light is in view before reducing detail.
     */
    PAST_CAP,
    /**
     * The renderer is off, the shape is unsupported, the pose hides the light, its ship is missing or the light has
     * zero reach or lies out of reach.
     */
    NOT_DRAWABLE,
    /** Removed but available for a keyed handoff. Visibility tracks its fade. */
    WAITING_UNDER_KEY,
    /** The group belongs to another level. */
    OTHER_LEVEL,
    /**
     * No light or pending handoff at this index or key. This includes a refused placement and a query before
     * startup.
     */
    NONE
}

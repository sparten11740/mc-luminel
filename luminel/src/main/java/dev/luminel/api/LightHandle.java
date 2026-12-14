package dev.luminel.api;

import java.util.Objects;
import java.util.Optional;

/**
 * Controls one light placed by {@link HandleLightGroup#add}. Removing it, clearing the group or owner, lease expiry
 * and leaving the level all retire the handle for good. Add a new light to get another handle.
 */
public final class LightHandle {
    LightHandle() {
    }

    /**
     * Replaces the light and renews its group's lease. Color and intensity ease over a tick when both the light and
     * group use smoothing. A retired handle ignores updates. Null is rejected.
     */
    public void set(Light light) {
        Objects.requireNonNull(light, "light");
        LuminelApi.engine().set(this, light);
    }

    /** Removes the light. If visible, it fades over three ticks. Repeated calls do nothing. */
    public void remove() {
        LuminelApi.engine().remove(this);
    }

    /** Returns the last value added or set, or an empty optional once the handle is removed. */
    public Optional<Light> light() {
        return Optional.ofNullable(LuminelApi.engine().light(this));
    }

    /**
     * Whether {@code visibility() > 0}. This includes partial fades and excludes lights waiting for a place or a
     * shadow.
     */
    public boolean drawn() {
        return visibility() > 0;
    }

    /**
     * Returns the fade for this frame from 0 (absent) to 1 (fully present), independent of intensity. Use
     * {@code 1 - visibility()} for your own glow. Before startup, after removal or when the renderer cannot draw
     * this light, the result is 0.
     *
     * <p>Luminel selects lights after mods render. When a light enters or leaves the selection, the value read in a
     * renderer can differ from the final picture by one frame's fade.
     */
    public float visibility() {
        return LuminelApi.engine().visibility(this);
    }

    /**
     * Returns the last frame's result for diagnostics or detail selection. A removed handle reports
     * {@link LightState#NONE}. Use {@link #visibility()} to blend a fallback.
     */
    public LightState state() {
        return LuminelApi.engine().state(this);
    }

    /**
     * Whether the box around this light's reach intersected the view when ranked last frame. Walls have no effect.
     * Returns false for a new, undrawable, set-aside or removed light that did not compete for a place.
     */
    public boolean inSight() {
        return LuminelApi.engine().inSight(this);
    }

    /** Whether this handle has permanently stopped controlling a light. */
    public boolean removed() {
        return LuminelApi.engine().removed(this);
    }
}

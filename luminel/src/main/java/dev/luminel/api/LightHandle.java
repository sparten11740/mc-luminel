package dev.luminel.api;

import java.util.Objects;
import java.util.Optional;

/**
 * A placed light, from {@link HandleLightGroup#add}. It is removed for good once its light is removed, cleared with
 * its group or owner, its lease runs out or its level is left; a removed handle does nothing, and a mod wanting its
 * light back adds a new one.
 */
public final class LightHandle {
    LightHandle() {
    }

    /**
     * Replaces the light, to move, recolor or dim it, drawn from the next frame, its color and intensity eased over
     * the tick while its group and the light are smooth ({@link AbstractLightGroup#smooth},
     * {@link Light#smooth(boolean)}). It renews the group's lease, as every call placing a light does. A removed
     * handle does nothing.
     */
    public void set(Light light) {
        Objects.requireNonNull(light, "light");
        LuminelApi.engine().set(this, light);
    }

    /** Takes the light away, fading it out over three ticks where drawn; a removed handle does nothing. */
    public void remove() {
        LuminelApi.engine().remove(this);
    }

    /** The light the handle draws now, as last added or set, or empty once the handle is removed. */
    public Optional<Light> light() {
        return Optional.ofNullable(LuminelApi.engine().light(this));
    }

    /**
     * Whether the light is drawn in this frame, {@code visibility() > 0}; a mod draws its own fallback glow while it is
     * not. False while the light waits past the cap or is set aside among its mod's farthest, waits for its first
     * shadow, is of a kind the backend does not draw ({@link LightStatus#draws}), while nothing draws light
     * ({@link LuminelApi#drawing()}), before Luminel starts and once removed; true while it fades in or out.
     */
    public boolean drawn() {
        return visibility() > 0;
    }

    /**
     * How visible the light is this frame, from 0 to 1: 1 when drawn whole, 0 when not drawn. It is between while the
     * light fades in or out, by its fade alone, not its intensity, and 0 wherever {@link #drawn()} is false. Asked from
     * a renderer, it is what Luminel draws the light at later in the same frame, so a mod draws its fallback at
     * {@code 1 - visibility()} and nothing pops. The frame's lights are chosen after the mods' renderers, so on the
     * frame a light joins or leaves them this is off by a frame's fade.
     */
    public float visibility() {
        return LuminelApi.engine().visibility(this);
    }

    /**
     * How the light fared in the last frame drawn ({@link LightState}), for logs, checks and a mod's own level of
     * detail: a fallback is drawn by {@link #visibility()}, never by this. {@code NONE} once removed.
     */
    public LightState state() {
        return LuminelApi.engine().state(this);
    }

    /**
     * Whether the light was in sight in the last frame drawn: the box round its reach lay partly in the camera's view,
     * walls aside. Lights in sight rank first at the cap, so a mod lowering its detail counts only those past the cap
     * ({@link #state()}). False where that frame didn't weigh it against the others: new, not drawable, set aside, or
     * removed.
     */
    public boolean inSight() {
        return LuminelApi.engine().inSight(this);
    }

    /** Whether the light is gone, for whatever reason, so the handle does nothing more. */
    public boolean removed() {
        return LuminelApi.engine().removed(this);
    }
}

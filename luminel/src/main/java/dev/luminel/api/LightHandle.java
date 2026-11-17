package dev.luminel.api;

import java.util.Objects;

/**
 * A placed light, from {@link LightGroup#add}. It is removed for good once its light is removed, cleared with its group
 * or owner, dropped by its group's {@link LightGroup#set}, its lease runs out or its level is left; a removed handle
 * does nothing, and a mod wanting its light back adds a new one.
 */
public final class LightHandle {
    LightHandle() {
    }

    /**
     * Replaces the light, to move, recolour or dim it, drawn from the next frame, its colour and intensity eased over
     * the tick while its group is smooth ({@link LightGroup#smooth}). A removed handle does nothing.
     */
    public void set(Light light) {
        Objects.requireNonNull(light, "light");
        LuminelApi.engine().set(this, light);
    }

    /** Takes the light away, fading it out over three ticks where drawn; a removed handle does nothing. */
    public void remove() {
        LuminelApi.engine().remove(this);
    }

    /** The light the handle draws now, as last added or set, or null once the handle is removed. */
    public Light light() {
        return LuminelApi.engine().light(this);
    }

    /**
     * Whether the light is drawn in this frame, {@code shown() > 0}; a mod draws its own fallback glow while it is not.
     * False while the light waits past the cap or is set aside among its mod's farthest, waits for its first shadow, is
     * of a kind the backend does not draw ({@link LightStatus#draws}), while nothing draws light
     * ({@link LuminelApi#drawing()}), before Luminel starts and once removed; true while it fades in or out.
     */
    public boolean drawn() {
        return shown() > 0;
    }

    /**
     * How strongly the light is drawn in this frame by its fade alone, not its intensity: 1 whole, between while it
     * fades, 0 wherever {@link #drawn()} is false. Asked from a renderer, it is the fade Luminel draws the light at
     * later in the same frame, so a mod draws its fallback at {@code 1 - shown()} and nothing pops. The frame's lights
     * are chosen after the mods' renderers, so on the frame a light joins or leaves them this is off by a frame's fade.
     */
    public float shown() {
        return LuminelApi.engine().shown(this);
    }

    /** Whether the light is gone, for whatever reason, so the handle does nothing more. */
    public boolean removed() {
        return LuminelApi.engine().removed(this);
    }
}

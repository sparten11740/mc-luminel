package dev.luminel.api;

import java.util.Objects;

/**
 * A placed light, given to the mod that added it ({@link LightGroup#add}): setting a new light moves, recolours or
 * dims it, removing it takes it away, and {@link #light()} gives back the light it draws. A handle is removed for good
 * once its light is removed, cleared with its group or owner, dropped by its group's {@link LightGroup#set}, its
 * group's lease runs out or its level is left; a removed handle does nothing more, and a mod that wants its light back
 * adds a new one.
 */
public final class LightHandle {
    LightHandle() {
    }

    /**
     * Replaces the light: a moved, recoloured or dimmed light is set this way, drawn changed from the next frame, its
     * colour and intensity eased over the tick while its group is smooth ({@link LightGroup#smooth}). A removed handle
     * does nothing.
     */
    public void set(Light light) {
        Objects.requireNonNull(light, "light");
        LuminelApi.engine().set(this, light);
    }

    /** Takes the light away; a removed handle does nothing. */
    public void remove() {
        LuminelApi.engine().remove(this);
    }

    /** The light the handle draws now, as last added or set, or null once the handle is removed. */
    public Light light() {
        return LuminelApi.engine().light(this);
    }

    /**
     * Whether the light is drawn in this frame, exactly {@code shown() > 0}, so that a mod keeping a fallback of its
     * own for each light, a lamp's own glow, draws it while this is false: false while the light waits past the cap for
     * a place or is set aside among its mod's farthest, while it waits for its first shadow volume, while the backend
     * drawing does not draw its kind ({@link LightStatus#draws}), whenever nothing on this client draws light
     * ({@link LuminelApi#drawing()}), before Luminel starts and once the handle is removed; true while it fades in or
     * out.
     */
    public boolean drawn() {
        return shown() > 0;
    }

    /**
     * How strongly the light is drawn in this frame, from 0 to 1, by its fade alone, not its intensity: 1 drawn whole,
     * between while it fades in or out, and 0 wherever {@link #drawn()} is false. Asked from a renderer, it is the
     * fade Luminel draws the light at later in the same frame, so a mod cross-fades its own fallback by it, its glow
     * drawn at {@code 1 - shown()}, and nothing pops or dips as Luminel's light takes its place or leaves it. Which
     * lights a frame draws is chosen only after the mods' renderers, so on the one frame a light takes a place, or
     * leaves the lights chosen, this is what it would be had nothing changed, a frame's share of the fade off.
     */
    public float shown() {
        return LuminelApi.engine().shown(this);
    }

    /** Whether the light is gone, for whatever reason, so the handle does nothing more. */
    public boolean removed() {
        return LuminelApi.engine().removed(this);
    }
}

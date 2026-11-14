package dev.luminel.api;

import java.util.Objects;

/**
 * A placed light, given to the mod that added it ({@link LightGroup#add}): setting a new light moves, recolours or
 * dims it, and removing it takes it away. A handle is removed for good once its light is removed, cleared with its
 * group or owner, its group's lease runs out or its level is left; a removed handle does nothing more, and a mod that
 * wants its light back adds a new one.
 */
public final class LightHandle {
    LightHandle() {
    }

    /** Replaces the light: a moved, recoloured or dimmed light is set this way. A removed handle does nothing. */
    public void set(Light light) {
        Objects.requireNonNull(light, "light");
        LuminelApi.engine().set(this, light);
    }

    /** Takes the light away; a removed handle does nothing. */
    public void remove() {
        LuminelApi.engine().remove(this);
    }

    /** Whether the light is gone, for whatever reason, so the handle does nothing more. */
    public boolean removed() {
        return LuminelApi.engine().removed(this);
    }
}

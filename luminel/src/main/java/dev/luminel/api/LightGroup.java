package dev.luminel.api;

import dev.luminel.api.engine.LightEngine;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Lights you replace together, matched by zero-based index. Keep list order stable so each lamp keeps its fade. If a
 * lamp can disappear from the middle, use a {@link KeyedLightGroup}. See {@link AbstractLightGroup} for timing and
 * limits.
 */
public final class LightGroup extends AbstractLightGroup {
    /** A group of the owner's, its lights belonging to that level, or to whichever the client is in for null. */
    LightGroup(LightOwner owner, Object level) {
        super(owner, level);
    }

    /**
     * Replaces the list and renews the lease. A light at an existing index updates in place, easing color and
     * intensity when smoothing is on. New indices fade in and missing ones fade out. You can submit the whole list
     * every client tick, even when nothing changes.
     *
     * <p>An empty list removes all indexed lights and leaves flashes running. Use {@link #clear()} to remove both. A
     * null list or entry throws {@link NullPointerException} without changing the lights.
     */
    public void set(List<? extends Light> lights) {
        Objects.requireNonNull(lights, "lights");
        List<Light> inOrder = new ArrayList<>(lights.size());
        for (Light light : lights) {
            inOrder.add(Objects.requireNonNull(light, "a light of those given"));
        }
        LightEngine engine = placing();
        if (engine != null) {
            engine.set(this, inOrder);
        }
    }

    /** Replaces the list with one light at index zero. Equivalent to {@code set(List.of(light))}. */
    public void set(Light light) {
        Objects.requireNonNull(light, "light");
        LightEngine engine = placing();
        if (engine != null) {
            engine.set(this, List.of(light));
        }
    }

    /** Whether {@code visibility(index) > 0}. Returns false for a missing index. */
    public boolean drawn(int index) {
        return visibility(index) > 0;
    }

    /**
     * Returns the fade from 0 to 1, or 0 for a missing index. Draw your fallback at {@code 1 - visibility(index)}.
     * See {@link LightHandle#visibility()}.
     */
    public float visibility(int index) {
        LightEngine engine = asking();
        return engine == null ? 0F : engine.visibility(this, index);
    }

    /**
     * Returns the last frame's result for this index, {@link LightState#OTHER_LEVEL} after leaving a bound level or
     * {@link LightState#NONE} for a missing light. Use {@link #visibility} for a fallback.
     */
    public LightState state(int index) {
        LightEngine engine = asking();
        return engine == null ? LightState.OTHER_LEVEL : engine.state(this, index);
    }

    /**
     * Whether this light's reach intersected the view when ranked last frame. Ignores walls. See
     * {@link LightHandle#inSight()}.
     */
    public boolean inSight(int index) {
        LightEngine engine = asking();
        return engine != null && engine.inSight(this, index);
    }

    @Override
    public LightGroup priority(LightPriority priority) {
        super.priority(priority);
        return this;
    }

    @Override
    public LightGroup follow(PoseSource pose) {
        super.follow(pose);
        return this;
    }

    @Override
    public LightGroup lease(int ticks) {
        super.lease(ticks);
        return this;
    }

    @Override
    public LightGroup noLease() {
        super.noLease();
        return this;
    }

    @Override
    public LightGroup shadows(boolean on) {
        super.shadows(on);
        return this;
    }

    @Override
    public LightGroup smooth(boolean on) {
        super.smooth(on);
        return this;
    }
}

package dev.luminel.api;

import dev.luminel.api.engine.LightEngine;
import java.util.Objects;

/**
 * Lights you add and remove independently, such as projectiles. Keep the {@link LightHandle} returned by each
 * {@link #add} to move or remove that light. See {@link AbstractLightGroup} for timing and limits.
 */
public final class HandleLightGroup extends AbstractLightGroup {
    /** A group of the owner's, its lights belonging to that level, or to whichever the client is in for null. */
    HandleLightGroup(LightOwner owner, Object level) {
        super(owner, level);
    }

    /**
     * Places a non-null light, renews the lease and returns a handle. If the level is inactive or placement exceeds
     * the storage limit, the returned handle is already {@link LightHandle#removed() removed}.
     */
    public LightHandle add(Light light) {
        Objects.requireNonNull(light, "light");
        LightEngine engine = placing();
        LightHandle handle = new LightHandle();
        if (engine != null) {
            engine.add(this, handle, light);
        }
        return handle;
    }

    @Override
    public HandleLightGroup priority(LightPriority priority) {
        super.priority(priority);
        return this;
    }

    @Override
    public HandleLightGroup follow(PoseSource pose) {
        super.follow(pose);
        return this;
    }

    @Override
    public HandleLightGroup lease(int ticks) {
        super.lease(ticks);
        return this;
    }

    @Override
    public HandleLightGroup noLease() {
        super.noLease();
        return this;
    }

    @Override
    public HandleLightGroup shadows(boolean on) {
        super.shadows(on);
        return this;
    }

    @Override
    public HandleLightGroup smooth(boolean on) {
        super.smooth(on);
        return this;
    }
}

package dev.luminel.api;

import dev.luminel.api.engine.LightEngine;
import java.util.Objects;

/**
 * A group whose lights are placed one by one ({@link #add}), each changed, asked after and removed by its handle
 * ({@link LightHandle}): for lights that each live a life of their own, such as projectiles or particles. Lights given
 * all at once go in a {@link LightGroup}, and lights by key in a {@link KeyedLightGroup}. Its settings and the threads
 * it may be called on are those every group has ({@link AbstractLightGroup}).
 */
public final class HandleLightGroup extends AbstractLightGroup {
    /** A group of the owner's, its lights belonging to that level, or to whichever the client is in for null. */
    HandleLightGroup(LightOwner owner, Object level) {
        super(owner, level);
    }

    /**
     * Places a light and gives its handle, renewing the lease, as every call placing a light does. Past 4096 of a
     * mod's lights, those farthest from the camera are kept but not drawn until the camera nears them; past 65,536 a
     * light is not placed, its handle comes back removed, nothing is thrown and the log says so once; so it comes back
     * from a group whose level the client has left.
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

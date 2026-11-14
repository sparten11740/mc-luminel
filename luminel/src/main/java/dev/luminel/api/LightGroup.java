package dev.luminel.api;

import java.util.Objects;

/**
 * Lights a mod keeps together: added, ranked, moved and taken away as one. A group has a priority for when there are
 * more lights than can be drawn ({@link #priority}), may move with a moving thing, its lights then given in that
 * thing's own coordinates ({@link #follow}), and may be leased, so that its lights go when whatever keeps them alive
 * stops renewing them ({@link #lease}). Clearing a group leaves it in use, with its priority, pose and lease.
 */
public final class LightGroup {
    private final LightOwner owner;

    LightGroup(LightOwner owner) {
        this.owner = owner;
    }

    /** The owner whose group this is. */
    public LightOwner owner() {
        return owner;
    }

    /** Places a light in the group and gives its handle, which changes or removes it. */
    public LightHandle add(Light light) {
        Objects.requireNonNull(light, "light");
        LightEngine engine = LuminelApi.engine();
        LightHandle handle = new LightHandle();
        engine.add(this, handle, light);
        return handle;
    }

    /** Takes every light of the group away; their handles are removed. */
    public void clear() {
        LuminelApi.engine().clear(this);
    }

    /** Sets how the group's lights rank when there are more than can be drawn; groups start {@code NORMAL}. */
    public LightGroup priority(LightPriority priority) {
        Objects.requireNonNull(priority, "priority");
        LuminelApi.engine().priority(this, priority);
        return this;
    }

    /**
     * Has the group's lights move with the pose given, asked each frame, their positions and facings read as the
     * pose's own coordinates; null puts them back in world coordinates.
     */
    public LightGroup follow(PoseSource pose) {
        LuminelApi.engine().follow(this, pose);
        return this;
    }

    /**
     * Leases the group for that many client ticks, at least one: unless {@link #renew()} is called within them, every
     * light of the group is taken away, and the lease starts over for whatever is added next. A renderer that renews
     * its group each time it draws keeps its lights exactly as long as it is drawn; ticks come twenty a second, so
     * the lease should outlast the gap between two frames.
     */
    public LightGroup lease(int ticks) {
        if (ticks < 1) {
            throw new IllegalArgumentException("A lease is at least one tick, not " + ticks);
        }
        LuminelApi.engine().lease(this, ticks);
        return this;
    }

    /** Starts the group's lease over; nothing happens if it has none. */
    public void renew() {
        LuminelApi.engine().renew(this);
    }

    @Override
    public String toString() {
        return "LightGroup[" + owner.modId() + "]";
    }
}

package dev.luminel.api;

import dev.luminel.api.engine.LightEngine;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A group whose lights are given all at once, as a list ({@link #set}), so a mod need keep nothing but the group, and
 * asked after by index ({@link #visibility}, {@link #state}). Lights that come and go mid-list or pass between groups
 * are kept by key instead, in a {@link KeyedLightGroup}, and lights placed one by one in a {@link HandleLightGroup}.
 * Its settings and the threads it may be called on are those every group has ({@link AbstractLightGroup}).
 */
public final class LightGroup extends AbstractLightGroup {
    /** A group of the owner's, its lights belonging to that level, or to whichever the client is in for null. */
    LightGroup(LightOwner owner, Object level) {
        super(owner, level);
    }

    /**
     * Makes the group's lights exactly these: each replaces the light at the same index, counted in the order given,
     * without fading, eased while the group and the light are smooth ({@link #smooth}). Lights at new indices fade in
     * and those past the list's end fade out, so an empty list clears the group. It renews the lease, as every call
     * placing a light does. Past 4096 of a mod's lights, those farthest from the camera are kept but not drawn until
     * the camera nears them; past 65,536 a light is not placed, nothing is thrown and the log says so once.
     *
     * <p>It costs well under a microsecond a light, so give the whole list every tick without comparing lights first:
     * an unchanged light changes nothing. A group cleared meanwhile, by its lease or by leaving the level, takes the
     * lights again as new, but for one made for that level, which takes none. A list holding null is refused, changing
     * nothing.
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

    /** Makes the group's light exactly this one, at index 0, as {@link #set(List)} does with a list of one. */
    public void set(Light light) {
        Objects.requireNonNull(light, "light");
        LightEngine engine = placing();
        if (engine != null) {
            engine.set(this, List.of(light));
        }
    }

    /**
     * Whether the group's light at that index, counted from 0 as {@link #set} counts, is drawn in this frame,
     * {@code visibility(index) > 0}; false where the group has no light. A mod keeps a fallback for each light that
     * is not.
     */
    public boolean drawn(int index) {
        return visibility(index) > 0;
    }

    /**
     * How visible the light is this frame, from 0 to 1: 1 when drawn whole, 0 when not drawn. That is the group's light
     * at that index, as {@link LightHandle#visibility()} says, and a fallback is drawn at {@code 1 - visibility}. It is
     * 0 where the group has no light there, which {@code state(index) == NONE} tells apart.
     */
    public float visibility(int index) {
        LightEngine engine = asking();
        return engine == null ? 0F : engine.visibility(this, index);
    }

    /**
     * How the group's light at that index fared in the last frame drawn ({@link LightState}), for logs, checks and a
     * mod's own level of detail: a fallback is drawn by {@link #visibility}, never by this. {@code NONE} where the
     * group has no light there.
     */
    public LightState state(int index) {
        LightEngine engine = asking();
        return engine == null ? LightState.OTHER_LEVEL : engine.state(this, index);
    }

    /**
     * Whether the group's light at that index was in sight in the last frame drawn: the box round its reach lay partly
     * in the camera's view, walls aside. Lights in sight rank first at the cap, so a mod lowering its detail counts
     * only those past the cap ({@link #state}). False where that frame didn't weigh it against the others: new, not
     * drawable, set aside, or none.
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

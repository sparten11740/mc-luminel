package dev.luminel.api;

import dev.luminel.api.LightEngine.GroupSettings;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * Lights a mod keeps together: added, ranked, moved and taken away as one. A group's lights are placed one by one,
 * each with a handle to change it by ({@link #add}), or all at once, the group's lights becoming exactly those given
 * ({@link #set(List)}), so that a mod need keep nothing but the group, and a light may be lit for a moment
 * ({@link #flash}). A group has a priority for when there are
 * more lights than can be drawn ({@link #priority}), may move with a moving thing, its lights then given in that
 * thing's own coordinates ({@link #follow}), may be leased, so that its lights go when whatever keeps them alive
 * stops renewing them ({@link #lease}), and casts shadows unless told not to, solid blocks stopping its lights
 * ({@link #shadows}), and changes its lights smoothly between ticks unless told not to ({@link #smooth}). Clearing a
 * group leaves it in use, with its priority, pose, lease, shadows and smoothing.
 *
 * <p>A group may be made on any thread, and given its settings on any thread until its first light is placed, so a
 * field may hold {@code owner.group().lease(20)} in an object made off the client's main thread; the settings go to
 * Luminel with that first light, and clearing or renewing the group before it does nothing. Its lights, and its
 * settings and clearing from then on, are the client's main thread's.
 */
public final class LightGroup {
    private final LightOwner owner;
    /** The lock the group's settings are given under until its first light, as they may be given on any thread. */
    private final Object lock = new Object();
    /**
     * Every setting given: handed to Luminel with the first light, then kept so that the pose lives as long as the
     * group, as Luminel holds it only weakly while the group is unlit.
     */
    private GroupSettings given = GroupSettings.NONE;
    /** Whether the settings went to Luminel with the group's first light; every setting goes straight there after. */
    private boolean handedOver;
    /** Whether the group has been given lights by add, and by a set of some, since it last had none. */
    private boolean added;
    private boolean setSome;

    LightGroup(LightOwner owner) {
        this.owner = owner;
    }

    /** A way a call places the group's lights: one by one, all at once, clearing them all, or a flash. */
    private enum Way {
        ADD, SET, CLEAR, FLASH
    }

    /** The owner whose group this is. */
    public LightOwner owner() {
        return owner;
    }

    /**
     * Places a light in the group and gives its handle, which changes or removes it. The light takes the group's next
     * position, the same positions {@link #set(List)} gives its lights by, so a group is given its lights one way, by
     * handles or by {@code set}, not both: a {@code set} would take the places of the lights added, as the log says
     * once for the mod. Past a generous number of a mod's lights, 4096 today, far more than any frame draws, those
     * farthest from the camera wait set aside, kept but not drawn until the camera nears them. Past 65,536 a light is
     * not placed, its handle comes back removed, nothing is thrown and the log says so once for the mod; lights taken
     * away make room.
     */
    public LightHandle add(Light light) {
        Objects.requireNonNull(light, "light");
        LightEngine engine = placing(Way.ADD);
        LightHandle handle = new LightHandle();
        engine.add(this, handle, light);
        return handle;
    }

    /**
     * Makes the group's lights exactly these, in the order given: each takes the place of the group's light at the same
     * position, counted in the order the group's lights were placed, by {@link #add} or by this alike, as {@link
     * LightHandle#set} would, so a group is given its lights this way or by handles, not both, as the log says once for
     * the mod. A light moved, recoloured or dimmed so keeps its place without fading out and in, drawn changed from the
     * next frame, its colour and intensity eased over the tick while the group is smooth ({@link #smooth}); a position
     * the group lacked is added and fades in, and the group's lights past the last position given are removed and fade
     * out, so an empty list clears the group. A handle of a light at a position kept stays live, its light the new one.
     * Setting a group's lights says it is alive, so it starts the group's lease over, as {@link #renew()} would.
     *
     * <p>The call costs well under a microsecond a light on the client's main thread, so a mod gives the whole list
     * every tick: 4,096 lamps setting their light each tick spend about 0.3 ms in it. A light the same as before
     * changes nothing on screen, so there is no need to compare lights first. It gives nothing back, as there is
     * nothing to keep: the positions are the lights' identity, and a group cleared meanwhile, by its lease running out
     * or the level being left, takes the lights again as new ones at the next call. A list holding null is refused,
     * changing nothing.
     */
    public void set(List<? extends Light> lights) {
        setInOrder(lights);
    }

    /**
     * Makes the group's lights exactly these, in the order the collection gives them, as {@link #set(List)} does.
     *
     * @deprecated The lights are matched by position, which a collection without an order, such as a {@code HashSet},
     *     need not keep from one call to the next: give a list, {@link #set(List)}.
     */
    @Deprecated(since = "0.1.0-alpha.4", forRemoval = true)
    public void set(Collection<? extends Light> lights) {
        setInOrder(lights);
    }

    /** Makes the group's lights exactly these, in the order the collection gives them, refusing a null among them. */
    private void setInOrder(Collection<? extends Light> lights) {
        Objects.requireNonNull(lights, "lights");
        List<Light> inOrder = new ArrayList<>(lights.size());
        for (Light light : lights) {
            inOrder.add(Objects.requireNonNull(light, "a light of those given"));
        }
        placing(inOrder.isEmpty() ? Way.CLEAR : Way.SET).set(this, inOrder);
    }

    /**
     * Lights a light for a moment, with no handle to keep: a muzzle flash, a spark, a spell's impact. It is drawn at
     * full strength at once, with no fade in (though with shadows, as every new light, only once its shadow is worked
     * out), stays that many client ticks (twenty make a second), counted from the first frame that draws it, so a
     * flash waiting for its shadow still shows its whole time, then fades out by itself over three ticks, as a removed
     * light does. It belongs to the group, moving with its pose and
     * taking its priority and shadows, and clearing the group, its lease running out or the level being left takes it
     * away sooner; it holds no position among the group's lights, so {@link #set(List)} leaves it be, and it
     * counts against the mod's lights placed at once. Before Luminel starts, when nothing could draw it, it is let go.
     * A flash of fewer than one tick is refused.
     */
    public void flash(Light light, int ticks) {
        Objects.requireNonNull(light, "light");
        if (ticks < 1) {
            throw new IllegalArgumentException("A flash lasts at least one tick, not " + ticks);
        }
        placing(Way.FLASH).flash(this, light, ticks);
    }

    /**
     * Whether the group's light at that position, counted from 0 in the order its lights were placed as
     * {@link #set(List)} counts them, is drawn in this frame, exactly {@code shown(position) > 0}, as
     * {@link LightHandle#drawn()} says of a handle's: so a mod giving its lights at once, with no handles, keeps a
     * fallback for each light that is not. A position the group has no light at is not drawn. It answers by position,
     * the lights' identity, so a mod asks of the lights it cares about and nothing is counted or made.
     */
    public boolean drawn(int position) {
        return shown(position) > 0;
    }

    /**
     * How strongly the group's light at that position, counted as {@link #drawn(int)} counts, is drawn in this frame,
     * from 0 to 1, by its fade alone, as {@link LightHandle#shown()} says of a handle's, asked from a renderer as well:
     * 0 wherever it is not drawn, or the group has no light there. A mod cross-fades its fallback for that light by it.
     */
    public float shown(int position) {
        return LuminelApi.engine().shown(this, position);
    }

    /**
     * Takes every light of the group away; their handles are removed. Before the group's first light it does nothing,
     * on any thread, there being nothing to take away.
     */
    public void clear() {
        if (beforeFirstLight()) {
            return;
        }
        placing(Way.CLEAR).clear(this);
    }

    /** Sets how the group's lights rank when there are more than can be drawn; groups start {@code NORMAL}. */
    public LightGroup priority(LightPriority priority) {
        Objects.requireNonNull(priority, "priority");
        return give(GroupSettings.NONE.priority(priority));
    }

    /**
     * Has the group's lights move with the pose given, asked each frame, their positions and facings read as the
     * pose's own coordinates; null puts them back in world coordinates. A group needs no pose for lights aboard one of
     * Sable's ships: a light at a block of the ship's plot, in a group without one, is drawn where the ship shows that
     * block ({@link Light}); a group following a pose is placed by its pose alone, though a light it gives at a block
     * of a ship's plot, the pose in the plot's coordinates, still lies aboard that ship, whose blocks shadow it.
     */
    public LightGroup follow(PoseSource pose) {
        return give(GroupSettings.NONE.follow(pose));
    }

    /**
     * Leases the group for that many client ticks, at least one: unless {@link #renew()} or {@link #set(List)} is
     * called within them, every light of the group is taken away, and the lease starts over for whatever is added next.
     * Set and renew a group from the client tick of what holds its lights, a block entity's or an entity's, and never
     * from its renderer: the client tick runs whether the thing is on screen or not, so the group keeps its lights as
     * long as the thing ticks and loses them a lease after it stops, as when its chunk unloads, while the game skips
     * the renderers of things whose own box is off screen though their light may fall on what is in view. Ticks come
     * twenty a second, and the group's smoothing ({@link #smooth}) eases what is set in each between them.
     */
    public LightGroup lease(int ticks) {
        if (ticks < 1) {
            throw new IllegalArgumentException("A lease is at least one tick, not " + ticks);
        }
        return give(GroupSettings.NONE.lease(ticks));
    }

    /**
     * Sets whether solid blocks stop the group's lights: with shadows on, a full opaque block between a light and a
     * surface keeps that light off it, as a wall stops the game's own light; off, light passes walls to its reach.
     * Every group starts with shadows on, as it will throughout a major version. A light's own block never shadows it,
     * nor the block a lit surface belongs to, so a light set inside a lamp block still lights round the lamp. Where
     * shadows are not drawn ({@link LightStatus#shadows()}), the lights are drawn without them.
     */
    public LightGroup shadows(boolean on) {
        return give(GroupSettings.NONE.shadows(on));
    }

    /**
     * Sets whether the group's lights change smoothly from frame to frame though they are set twenty times a second, as
     * a mod sets them from a client tick. Every group starts smooth, as it will throughout a major version: the light
     * last set in a client tick at each position, by {@link #set(List)} or its handle's {@link LightHandle#set},
     * is the tick's keyframe, and each frame draws its colour and intensity eased from the keyframe before, by how far
     * the frame falls between the ticks, so at most a tick behind, and a light dimmed, brightened or recoloured a step
     * a tick breathes or glides rather than steps. Its place, facing, cone and reach are never eased, drawn as set from
     * the next frame, so a list given in another order never sweeps a light across the room; lights added still fade
     * in, those taken away fade out, a flash is drawn whole at once, and the lights are ranked at the cap as set, not
     * as eased. Not smooth, each light is drawn exactly as set from the next frame, for a chase or a strobe that wants
     * hard edges. A light that moves between ticks follows a pose ({@link #follow}) rather than being set each frame.
     */
    public LightGroup smooth(boolean on) {
        return give(GroupSettings.NONE.smooth(on));
    }

    /**
     * Starts the group's lease over; nothing happens if it has none, nor, on any thread, before the group's first
     * light, whose placing starts the lease.
     */
    public void renew() {
        if (beforeFirstLight()) {
            return;
        }
        LuminelApi.engine().renew(this);
    }

    /**
     * Gives the group a setting: kept here until its first light, on any thread, and handed to Luminel with it;
     * straight to Luminel after, on the client's main thread.
     */
    private LightGroup give(GroupSettings setting) {
        synchronized (lock) {
            if (!handedOver) {
                given = setting.over(given);
                return this;
            }
        }
        LuminelApi.engine().settings(this, setting);
        synchronized (lock) {
            given = setting.over(given);
        }
        return this;
    }

    /** Whether the group has yet to have its first light placed, so that Luminel knows nothing of it yet. */
    private boolean beforeFirstLight() {
        synchronized (lock) {
            return !handedOver;
        }
    }

    /**
     * The engine a call placing lights the way given goes to, once its thread is checked: the group's settings given
     * before are handed to it first, with the first such call, and a group given lights both by add and by set since
     * it last had none, cleared by any means or emptied, is logged once for its owner.
     */
    private LightEngine placing(Way way) {
        LightEngine engine = LuminelApi.engine();
        boolean mixed;
        synchronized (lock) {
            if (!handedOver) {
                handedOver = true;
                if (given != GroupSettings.NONE) {
                    engine.settings(this, given);
                }
            }
            boolean otherWay = way == Way.ADD ? setSome : way == Way.SET && added;
            if (way == Way.CLEAR || otherWay && !engine.hasLights(this)) {
                added = false;
                setSome = false;
            }
            added |= way == Way.ADD;
            setSome |= way == Way.SET;
            mixed = added && setSome;
        }
        if (mixed) {
            owner.logMixingOnce();
        }
        return engine;
    }

    @Override
    public String toString() {
        return "LightGroup[" + owner.modId() + "]";
    }
}

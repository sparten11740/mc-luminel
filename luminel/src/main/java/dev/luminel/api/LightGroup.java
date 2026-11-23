package dev.luminel.api;

import dev.luminel.api.LightEngine.GroupSettings;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * Lights a mod keeps together, ranked, moved and taken away as one. Its lights are placed one by one with handles
 * ({@link #add}) or all at once ({@link #set(List)}), so a mod need keep nothing but the group; {@link #flash} lights
 * one for a moment. Its settings are {@link #priority}, a pose to {@link #follow}, a {@link #lease}, {@link #shadows}
 * and {@link #smooth}; clearing a group leaves it in use with its settings.
 *
 * <p>A group may be made, and given settings, on any thread until its first light, so a field made off the client's
 * main thread may hold {@code owner.group().lease(20)}; clearing or renewing it before then does nothing. Its lights,
 * and its settings and clearing after, belong to the client's main thread.
 *
 * <p>A group made for a level ({@link LightOwner#group(Object)}) places lights only while the client is in it, every
 * call placing or clearing its lights doing nothing otherwise; once the client is in another level, for good.
 */
public final class LightGroup {
    private final LightOwner owner;
    /** The level its lights belong to, held weakly so a group kept by a mod keeps no level alive; null for any. */
    private final WeakReference<Object> level;
    /** Whether the client has been seen in another level than the group's, after which it places no light. */
    private volatile boolean levelLeft;
    /** Whether the client has been seen in the group's level, so that its leaving it is no mistake of the mod's. */
    private volatile boolean levelSeen;
    /** Guards the settings, which may be given on any thread until the first light. */
    private final Object lock = new Object();
    /**
     * Every setting given, handed to Luminel with the first light and kept after so the pose lives as long as the
     * group, as Luminel holds it only weakly while the group is unlit.
     */
    private GroupSettings given = GroupSettings.NONE;
    /** Whether the settings went to Luminel with the group's first light; every setting goes straight there after. */
    private boolean handedOver;
    /** Whether the group has been given lights by add, and by a set of some, since it last had none. */
    private boolean added;
    private boolean setSome;

    /** A group of the owner's, its lights belonging to that level, or to whichever the client is in for null. */
    LightGroup(LightOwner owner, Object level) {
        this.owner = owner;
        this.level = level == null ? null : new WeakReference<>(level);
    }

    /** A way a call places the group's lights: one by one, all at once, clearing them all, or a flash. */
    private enum Way {
        ADD, SET, CLEAR, FLASH
    }

    /** The owner whose group this is. */
    public LightOwner owner() {
        return owner;
    }

    /** Whether the group was made for that level, by identity; false for a group for any level. */
    boolean madeFor(Object level) {
        return this.level != null && this.level.get() == level;
    }

    /**
     * Places a light and gives its handle. It takes the group's next index, the indices {@link #set(List)} counts by,
     * so give a group its lights by handles or by {@code set}, not both (the log says so once for the mod). Past
     * 4096 of a mod's lights, those farthest from the camera are kept but not drawn until the camera nears them; past
     * 65,536 a light is not placed, its handle comes back removed, nothing is thrown and the log says so once; so it
     * comes back from a group whose level the client has left.
     */
    public LightHandle add(Light light) {
        Objects.requireNonNull(light, "light");
        LightEngine engine = placing(Way.ADD);
        LightHandle handle = new LightHandle();
        if (engine != null) {
            engine.add(this, handle, light);
        }
        return handle;
    }

    /**
     * Makes the group's lights exactly these: each replaces the light at the same index, counted in the order the
     * group's lights were placed (by {@link #add} or by this), as {@link LightHandle#set} would, without fading, eased
     * while the group is {@link #smooth}. Lights at new indices fade in and those past the list's end fade out, so an
     * empty list clears the group; handles at kept indices stay live. It starts the lease over, as {@link #renew()}
     * does. Give a group its lights this way or by handles, not both.
     *
     * <p>It costs well under a microsecond a light, so give the whole list every tick without comparing lights first:
     * an unchanged light changes nothing. A group cleared meanwhile, by its lease or by leaving the level, takes the
     * lights again as new, but for one made for that level, which takes none. A list holding null is refused, changing
     * nothing.
     */
    public void set(List<? extends Light> lights) {
        setInOrder(lights);
    }

    /**
     * Makes the group's lights exactly these, in the collection's order, as {@link #set(List)} does.
     *
     * @deprecated Lights are matched by index, which an unordered collection such as a {@code HashSet} need not
     *     keep between calls: use {@link #set(List)}.
     */
    @Deprecated(since = "0.1.0-alpha.4", forRemoval = true)
    public void set(Collection<? extends Light> lights) {
        setInOrder(lights);
    }

    private void setInOrder(Collection<? extends Light> lights) {
        Objects.requireNonNull(lights, "lights");
        List<Light> inOrder = new ArrayList<>(lights.size());
        for (Light light : lights) {
            inOrder.add(Objects.requireNonNull(light, "a light of those given"));
        }
        LightEngine engine = placing(inOrder.isEmpty() ? Way.CLEAR : Way.SET);
        if (engine != null) {
            engine.set(this, inOrder);
        }
    }

    /**
     * Lights a light for a moment, with no handle: a muzzle flash, a spark, a spell's impact. It is drawn whole at once
     * (with shadows, once its shadow is worked out), stays that many client ticks from the first frame that draws it,
     * then fades out over three ticks. It takes the group's pose, priority and shadows and goes sooner if the group is
     * cleared, its lease runs out or the level is left; it holds no index, so {@link #set(List)} leaves it be, but
     * counts against the mod's lights. Before Luminel starts it is let go. Fewer than one tick is refused.
     */
    public void flash(Light light, int ticks) {
        Objects.requireNonNull(light, "light");
        if (ticks < 1) {
            throw new IllegalArgumentException("A flash lasts at least one tick, not " + ticks);
        }
        LightEngine engine = placing(Way.FLASH);
        if (engine != null) {
            engine.flash(this, light, ticks);
        }
    }

    /**
     * Whether the group's light at that index, counted from 0 as {@link #set(List)} counts, is drawn in this frame,
     * {@code shown(index) > 0}, as {@link LightHandle#drawn()} says; false where the group has no light. A mod
     * setting its lights without handles keeps a fallback for each light that is not.
     */
    public boolean drawn(int index) {
        return shown(index) > 0;
    }

    /**
     * The fade of the group's light at that index in this frame, from 0 to 1, as {@link LightHandle#shown()} says;
     * 0 where it is not drawn or the group has no light there.
     */
    public float shown(int index) {
        return LuminelApi.engine().shown(this, index);
    }

    /**
     * Takes every light away, each fading out over three ticks where drawn, and removes their handles; does nothing
     * before the first light, on any thread.
     */
    public void clear() {
        if (beforeFirstLight()) {
            return;
        }
        LightEngine engine = placing(Way.CLEAR);
        if (engine != null) {
            engine.clear(this);
        }
    }

    /** Sets how the group's lights rank when there are more than can be drawn; groups start {@code NORMAL}. */
    public LightGroup priority(LightPriority priority) {
        Objects.requireNonNull(priority, "priority");
        return give(GroupSettings.NONE.priority(priority));
    }

    /**
     * Has the group's lights move with the pose, asked each frame, their positions and facings in its coordinates;
     * null puts them back in world coordinates. Lights aboard one of Sable's ships need no pose ({@link Light}); a
     * group following one is placed by the pose alone, though lights it gives in a ship's plot coordinates still lie
     * aboard that ship, shadowed by its blocks.
     */
    public LightGroup follow(PoseSource pose) {
        return give(GroupSettings.NONE.follow(pose));
    }

    /**
     * Leases the group for that many client ticks (twenty a second), at least one: unless {@link #renew()} or
     * {@link #set(List)} is called within them, its lights are taken away, and the lease starts over with whatever is
     * added next. Set and renew from the client tick of what holds the lights, never its renderer: the tick runs while
     * the thing is off screen, where the game skips its renderer though its light may be in view, and stops when its
     * chunk unloads. Given again, it starts over at the ticks given, never added to the last, and changes no other
     * setting.
     */
    public LightGroup lease(int ticks) {
        if (ticks < 1) {
            throw new IllegalArgumentException("A lease is at least one tick, not " + ticks);
        }
        return give(GroupSettings.NONE.lease(ticks));
    }

    /**
     * Sets whether full opaque blocks stop the group's lights; off, light passes walls to its reach. On by default,
     * throughout a major version. A light's own block never shadows it, nor the block a lit surface belongs to, so a
     * light inside a lamp block still lights round it. Where {@link LightStatus#shadows()} is false, lights have none.
     */
    public LightGroup shadows(boolean on) {
        return give(GroupSettings.NONE.shadows(on));
    }

    /**
     * Sets whether the group's lights' colour and intensity are eased between client ticks, from the last light set at
     * each index in one tick to the last set in the next, so at most a tick behind. On by default, throughout a
     * major version. Place, facing, cone and reach are never eased, added and removed lights still fade, and lights are
     * ranked at the cap as set. Off, each light is drawn exactly as set from the next frame, for a chase or a strobe.
     * A light moving between ticks follows a pose ({@link #follow}).
     */
    public LightGroup smooth(boolean on) {
        return give(GroupSettings.NONE.smooth(on));
    }

    /**
     * Starts the group's lease over; nothing happens without a lease, nor, on any thread, before the first light, which
     * starts it.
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
     * The engine for a call placing lights, its thread checked, or null for a group whose level the client is not in:
     * the first such call hands it the settings given before, and a group given lights by both add and set since it
     * last had none is logged once for its owner.
     */
    private LightEngine placing(Way way) {
        LightEngine engine = LuminelApi.engine();
        if (outOfLevel(engine)) {
            return null;
        }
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

    /**
     * Whether the group was made for a level the client is not in now. Once the client is seen in another, or the
     * level is forgotten, it stays so though the client come back to the object; while the client is in none, as
     * between levels, it is so only until the client enters the group's. A group never seen in its level is logged
     * once for its mod as it is left.
     */
    private boolean outOfLevel(LightEngine engine) {
        if (level == null || levelLeft) {
            return levelLeft;
        }
        Object own = level.get();
        Object now = engine.level();
        levelSeen |= own != null && own == now;
        levelLeft = own == null || now != null && now != own;
        if (levelLeft && !levelSeen) {
            owner.logOtherLevelOnce(own);
        }
        return levelLeft || own != now;
    }

    @Override
    public String toString() {
        return "LightGroup[" + owner.modId() + "]";
    }
}

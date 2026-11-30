package dev.luminel.api;

import dev.luminel.api.LightEngine.GroupSettings;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Lights a mod keeps together, ranked, moved and taken away as one. Its lights are placed one by one with handles
 * ({@link #add}), all at once by index ({@link #set(List)}), by key ({@link #set(Map)}) or by where each lies
 * ({@link #setByPlace}), so a mod need keep nothing but the group; {@link #flash} lights one for a moment. Its
 * settings are {@link #priority}, a pose to {@link #follow}, a {@link #lease}, {@link #shadows}, {@link #smooth} and
 * {@link #shareKeys}; clearing a group leaves it in use with its settings.
 *
 * <p>A group may be made, and given settings, on any thread until its first light (or its first {@link #shownFor}), so
 * a field made off the client's main thread may hold {@code owner.group().lease(20)}; clearing or renewing it before
 * then does nothing. Its lights, and its settings and clearing after, belong to the client's main thread.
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
    /**
     * Whether the settings went to Luminel with the group's first light, or as it was first asked by key; every setting
     * goes straight there after. Written under the lock, read without it where a stale false only takes the lock.
     */
    private volatile boolean handedOver;
    /** Whether the group has been given lights by add, by a set of some and by a set by key, since it last had none. */
    private boolean added;
    private boolean setSome;
    private boolean keyedSome;
    /** Whether lights lying alike in one set by place have been logged, which is done once for the group. */
    private final AtomicBoolean alikeLogged = new AtomicBoolean();

    /** A group of the owner's, its lights belonging to that level, or to whichever the client is in for null. */
    LightGroup(LightOwner owner, Object level) {
        this.owner = owner;
        this.level = level == null ? null : new WeakReference<>(level);
    }

    /** A way a call places the group's lights: one by one, all at once by index or by key, clearing them, a flash. */
    private enum Way {
        ADD, SET, KEYED, CLEAR, FLASH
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
     * Makes the group's lights exactly these, each kept by its key whatever the map's order: a key given again keeps
     * its light, with its place, fade, stand-in blocks and shadow, taking the new value as {@link LightHandle#set}
     * would, eased while the group is {@link #smooth}; a new key fades in, a key left out is taken away, fading out,
     * and an empty map clears the group. It starts the lease over, as {@link #renew()} does. Keys compare by
     * {@code equals}, so give values that never change, such as a block's packed position, a record, or where the
     * light lies ({@link LightKey#at}, as {@link #setByPlace} keys). From 0.1.0-alpha.23.
     *
     * <p>A light taken away, left out here, cleared, or by its owner or lease, stays its key's while it fades out, and
     * at least until the next frame however many ticks pass: setting the key again then, here or, where both
     * {@link #shareKeys share keys}, in another of the owner's groups alike in shadows and pose, continues that light
     * ({@link #continued}). A light another group holds is never taken from it, and leaving the level keeps none.
     *
     * <p>Ask such a group by key ({@link #shownFor}): by index it answers 0. Give a group its lights one way: this
     * takes away lights given by {@link #add} or a list first, as they take away lights given by key, and the log says
     * so once for the mod. It costs one look-up a key beside what {@link #set(List)} costs. A null map, key or light is
     * refused, changing nothing, and so is a map holding keys equal to one another, as an {@code IdentityHashMap} may.
     */
    public void set(Map<?, ? extends Light> lights) {
        Objects.requireNonNull(lights, "lights");
        lights.forEach(LightGroup::checkKeyed);
        Map<?, ? extends Light> byKey = Map.copyOf(lights);
        LightEngine engine = placing(byKey.isEmpty() ? Way.CLEAR : Way.KEYED);
        if (engine != null) {
            engine.set(this, byKey);
        }
    }

    /**
     * Makes the group's lights exactly these, each kept by where it lies ({@link LightKey#at}) as {@link #set(Map)}
     * keeps lights by key, so a light another group sharing keys let go where one of these lies is continued, however
     * each group worked its place out. Lights lying alike are told apart by their order among themselves, the first
     * keyed by {@code LightKey.at}, and logged once for the group, as two lights at one place light it twice. It costs
     * what {@code set(Map)} costs, and a key the first time a light is given. A null list or light is refused, changing
     * nothing. From 0.1.0-alpha.25.
     */
    public void setByPlace(List<? extends Light> lights) {
        Objects.requireNonNull(lights, "lights");
        Map<LightKey, Light> byPlace = new HashMap<>(lights.size() * 2);
        LightKey alike = null;
        for (Light light : lights) {
            LightKey key = LightKey.at(Objects.requireNonNull(light, "a light of those given"));
            while (byPlace.putIfAbsent(key, light) != null) {
                alike = alike == null ? key : alike;
                key = key.next();
            }
        }
        if (alike != null) {
            logAlikeOnce(alike);
        }
        LightEngine engine = placing(byPlace.isEmpty() ? Way.CLEAR : Way.KEYED);
        if (engine != null) {
            engine.set(this, Collections.unmodifiableMap(byPlace));
        }
    }

    /** Tells the log, the first time only for the group, that it was set lights lying alike by place. */
    private void logAlikeOnce(LightKey place) {
        if (alikeLogged.compareAndSet(false, true)) {
            LuminelApi.LOG.log(System.Logger.Level.WARNING, owner.modId() + " set a group of its lights by place with"
                + " two lying alike, at " + place + ": two lights at one place light it as brightly as both, most"
                + " likely a mistake. Luminel keeps each, told apart by their order; this is said once for the group.");
        }
    }

    /** Refuses a null key or light given by key. */
    private static void checkKeyed(Object key, Light light) {
        Objects.requireNonNull(key, "a key of those given");
        Objects.requireNonNull(light, "the light of a key given");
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
     * cleared, its lease runs out or the level is left; it holds no index or key, so a set leaves it be, but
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
     * Whether the group's light for that key, as {@link #set(Map)} keeps it, is drawn in this frame,
     * {@code shownFor(key) > 0}. From 0.1.0-alpha.23.
     */
    public boolean drawnFor(Object key) {
        return shownFor(key) > 0;
    }

    /**
     * The fade of the group's light for that key in this frame, from 0 to 1, as {@link LightHandle#shown()} says; where
     * the group holds none, that of the light waiting under the key that its next {@link #set(Map)} would continue, so
     * a fallback drawn at {@code 1 - shownFor(key)} meets a light another group let go; 0 where neither is drawn. Asked
     * before the group's first light, it hands Luminel the settings given, as that light would. From 0.1.0-alpha.23.
     */
    public float shownFor(Object key) {
        Objects.requireNonNull(key, "key");
        LightEngine engine = LuminelApi.engine();
        if (!handedOver) {
            synchronized (lock) {
                handOver(engine);
            }
        }
        return engine.shownFor(this, key);
    }

    /**
     * How the group's light for that key fared in the last frame drawn ({@link LightState}), for logs and checks: a
     * fallback is drawn by {@link #shownFor}, never by this. Asked before the group's first light, it hands Luminel the
     * settings given, as {@code shownFor} does. From 0.1.0-alpha.25.
     */
    public LightState whyFor(Object key) {
        Objects.requireNonNull(key, "key");
        LightEngine engine = LuminelApi.engine();
        if (outOfLevel(engine) && levelLeft) {
            return LightState.OTHER_LEVEL;
        }
        if (!handedOver) {
            synchronized (lock) {
                handOver(engine);
            }
        }
        return engine.whyFor(this, key);
    }

    /**
     * Whether the group's last {@link #set(Map)} took its light for that key from those waiting under it, continuing a
     * light taken away, here or in a group sharing keys, rather than lighting a new one; false where the group holds
     * no light for the key, and once another set follows. From 0.1.0-alpha.23.
     */
    public boolean continued(Object key) {
        return LuminelApi.engine().continued(this, Objects.requireNonNull(key, "key"));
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
     * aboard that ship, shadowed by its blocks. Groups sharing keys pass lights kept by place ({@link LightKey}) only
     * under the same pose object, so give the groups of one moving thing one pose.
     */
    public LightGroup follow(PoseSource pose) {
        return give(GroupSettings.NONE.follow(pose));
    }

    /**
     * Leases the group for that many client ticks (twenty a second), at least one: unless {@link #renew()} or a set
     * ({@link #set(List)}, {@link #set(Map)}) is called within them, its lights are taken away, and the lease starts
     * over with whatever is added next. Set and renew from the client tick of what holds the lights, never its
     * renderer: the tick runs while the thing is off screen, where the game skips its renderer though its light may
     * be in view, and stops when its chunk unloads. Given again, it starts over at the ticks given, never added to the
     * last, and changes no other setting.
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
     * each index or key in one tick to the last set in the next, so at most a tick behind. On by default, throughout a
     * major version. Place, facing, cone and reach are never eased, added and removed lights still fade, and lights are
     * ranked at the cap as set. Off, each light is drawn exactly as set from the next frame, for a chase or a strobe,
     * or, standing in, once the terrain shows its blocks ({@link Light#standingIn}). A light moving between ticks
     * follows a pose ({@link #follow}).
     */
    public LightGroup smooth(boolean on) {
        return give(GroupSettings.NONE.smooth(on));
    }

    /**
     * Sets whether lights the group takes away by key may be continued by the owner's other groups sharing keys, and
     * the group may continue theirs, as {@link #set(Map)} says, so a light passed from one to another in a tick keeps
     * its fade, stand-in blocks and shadow; a light passes only between groups alike in shadows and in following a pose
     * or not, and by place ({@link LightKey}) only under the same pose object, as a place on one moving thing is not
     * one on another (from 0.1.0-alpha.25): a key of the mod's own naming the thing, such as
     * {@code record Aboard(UUID thing, LightKey at)}, passes lights between poses. Off by default, so groups giving the
     * same keys apart never trade lights. From 0.1.0-alpha.23.
     */
    public LightGroup shareKeys(boolean on) {
        return give(GroupSettings.NONE.shareKeys(on));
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
     * the first such call hands it the settings given before, a group given lights by both add and set since it last
     * had none is logged once for its owner, and so is one given lights by key and another way, which the engine takes
     * away first.
     */
    private LightEngine placing(Way way) {
        LightEngine engine = LuminelApi.engine();
        if (outOfLevel(engine)) {
            return null;
        }
        boolean mixed;
        boolean byKeyAndOtherwise;
        synchronized (lock) {
            handOver(engine);
            if (way == Way.CLEAR || givenOtherwise(way) && !engine.hasLights(this)) {
                added = false;
                setSome = false;
                keyedSome = false;
            }
            byKeyAndOtherwise = way == Way.KEYED ? added || setSome : keyedSome && (way == Way.ADD || way == Way.SET);
            added = way == Way.ADD || added && !byKeyAndOtherwise;
            setSome = way == Way.SET || setSome && !byKeyAndOtherwise;
            keyedSome = way == Way.KEYED || keyedSome && !byKeyAndOtherwise;
            mixed = added && setSome;
        }
        if (mixed) {
            owner.logMixingOnce();
        }
        if (byKeyAndOtherwise) {
            owner.logKeyedMixingOnce();
        }
        return engine;
    }

    /**
     * Hands the engine the settings given so far, the first time only, after which every setting goes straight to it;
     * called holding the lock.
     */
    private void handOver(LightEngine engine) {
        if (!handedOver) {
            handedOver = true;
            if (given != GroupSettings.NONE) {
                engine.settings(this, given);
            }
        }
    }

    /** Whether the group was given lights since it last had none another way than this one places them. */
    private boolean givenOtherwise(Way way) {
        return switch (way) {
            case ADD -> setSome || keyedSome;
            case SET -> added || keyedSome;
            case KEYED -> added || setSome;
            default -> false;
        };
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

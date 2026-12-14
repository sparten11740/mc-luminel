package dev.luminel.api;

import dev.luminel.api.engine.GroupSettings;
import dev.luminel.api.engine.LightEngine;
import java.lang.ref.WeakReference;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * What every kind of group shares: lights a mod keeps together, ranked, moved and taken away as one, given as a list
 * ({@link LightGroup}), by key ({@link KeyedLightGroup}) or one by one with handles ({@link HandleLightGroup}). Its
 * settings are {@link #priority}, a pose to {@link #follow}, a {@link #lease}, {@link #shadows} and {@link #smooth},
 * each read back by its getter; {@link #flash} lights one for a moment, and clearing a group leaves it in use with its
 * settings.
 *
 * <p>A group may be made, given settings and asked them on any thread until its first light (or a keyed group's first
 * question by key), so a field made off the client's main thread may hold {@code owner.newGroup().lease(20)};
 * clearing or renewing it before then does nothing. Its lights, and its settings and clearing after, belong to the
 * client's main thread; its getters answer on any.
 *
 * <p>A group made for a level ({@link LightOwner#newGroup(Object)}) places lights only while the client is in it,
 * every call placing or clearing its lights doing nothing otherwise; once the client is in another level, for good.
 */
public abstract sealed class AbstractLightGroup permits LightGroup, KeyedLightGroup, HandleLightGroup {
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
    private GroupSettings given = GroupSettings.none();
    /**
     * Whether the settings went to Luminel with the group's first light, or as it was first asked by key; every setting
     * goes straight there after. Written under the lock, read without it where a stale false only takes the lock.
     */
    private volatile boolean handedOver;

    /** A group of the owner's, its lights belonging to that level, or to whichever the client is in for null. */
    AbstractLightGroup(LightOwner owner, Object level) {
        this.owner = owner;
        this.level = level == null ? null : new WeakReference<>(level);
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
     * Lights a light for a moment, with no handle: a muzzle flash, a spark, a spell's impact. It is drawn whole at once
     * (with shadows, once its shadow is worked out), stays that many client ticks from the first frame that draws it,
     * then fades out over three ticks. It takes the group's pose, priority and shadows, renews its lease as every call
     * placing a light does, and goes sooner if the group is cleared, its lease runs out or the level is left; it holds
     * no index or key, so a set leaves it be, but counts against the mod's lights. It never stands in
     * ({@link Light#standsIn(boolean)}). Before Luminel starts it is let go. Fewer than one tick lasts one.
     */
    public void flash(Light light, int ticks) {
        Objects.requireNonNull(light, "light");
        LightEngine engine = placing();
        if (engine != null) {
            engine.flash(this, light, Math.max(ticks, 1));
        }
    }

    /**
     * Takes every light away, each fading out over three ticks where drawn, and removes their handles; does nothing
     * before the first light, on any thread.
     */
    public void clear() {
        if (beforeFirstLight()) {
            return;
        }
        LightEngine engine = placing();
        if (engine != null) {
            engine.clear(this);
        }
    }

    /** Sets how the group's lights rank when there are more than can be drawn; groups start {@code NORMAL}. */
    public AbstractLightGroup priority(LightPriority priority) {
        Objects.requireNonNull(priority, "priority");
        return give(GroupSettings.none().priority(priority));
    }

    /**
     * Has the group's lights move with the pose, asked each frame, their positions and facings in its coordinates;
     * null puts them back in world coordinates. Lights aboard one of Sable's ships need no pose ({@link Light}); a
     * group following one is placed by the pose alone, though lights it gives in a ship's plot coordinates still lie
     * aboard that ship, shadowed by its blocks. Groups sharing keys pass lights kept by place ({@link LightKey}) only
     * under the same pose object, so give the groups of one moving thing one pose.
     */
    public AbstractLightGroup follow(PoseSource pose) {
        return give(GroupSettings.none().follow(pose));
    }

    /**
     * Leases the group for that many client ticks (twenty a second): unless a call placing a light (a set,
     * {@link HandleLightGroup#add}, {@link LightHandle#set} or {@link #flash}) or {@link #renew()} comes within them,
     * its lights are taken away, and the lease starts over with whatever is placed next. Place and renew from the
     * client tick of what holds the lights, never its renderer: the tick runs while the thing is off screen, where the
     * game skips its renderer though its light may be in view, and stops when its chunk unloads. Only ticks the level
     * runs count, none while the game is paused or the level frozen ({@code /tick freeze}), as its tickers stop then
     * too. Given again, it starts over at the ticks given, never added to the last, and changes no other setting. A
     * group has no lease until given one; fewer than one tick gives it none.
     */
    public AbstractLightGroup lease(int ticks) {
        return give(GroupSettings.none().lease(ticks));
    }

    /** Drops the group's lease, so its lights stay until taken away; as {@code lease(0)}. */
    public AbstractLightGroup noLease() {
        return give(GroupSettings.none().lease(0));
    }

    /**
     * Sets whether full opaque blocks stop the group's lights; off, light passes walls to its reach. On by default,
     * throughout a major version. A light's own block never shadows it, nor the block a lit surface belongs to, so a
     * light inside a lamp block still lights round it. Where {@link LightStatus#shadows()} is false, lights have none.
     */
    public AbstractLightGroup shadows(boolean on) {
        return give(GroupSettings.none().shadows(on));
    }

    /**
     * Sets whether the group's lights' color and intensity are eased between client ticks, from the last light set at
     * each index or key in one tick to the last set in the next, so at most a tick behind. A light is eased only where
     * it is smooth too ({@link Light#smooth(boolean)}), so one group may hold a light that flickers among lights that
     * ease. On by default, throughout a major version. Place, facing, cone and reach are never eased, added and removed
     * lights still fade, and lights are ranked at the cap as set. Off, each light is drawn exactly as set from the next
     * frame, for a chase or a strobe, or, standing in, once the terrain shows its blocks
     * ({@link Light#standsIn(boolean)}). A light moving between ticks follows a pose ({@link #follow}).
     */
    public AbstractLightGroup smooth(boolean on) {
        return give(GroupSettings.none().smooth(on));
    }

    /**
     * Starts the group's lease over, as every call placing a light does; nothing happens without a lease, nor, on any
     * thread, before the first light, which starts it.
     */
    public void renew() {
        if (beforeFirstLight()) {
            return;
        }
        LuminelApi.engine().renew(this);
    }

    /** How the group's lights rank at the cap, as given, or {@code NORMAL}. */
    public LightPriority priority() {
        return settings().priority();
    }

    /** The pose the group's lights follow, as given, or empty for world coordinates. */
    public Optional<PoseSource> pose() {
        return Optional.ofNullable(settings().pose());
    }

    /** The group's lease in client ticks, as given, or empty where it has none. */
    public OptionalInt leaseTicks() {
        int ticks = settings().leaseTicks();
        return ticks > 0 ? OptionalInt.of(ticks) : OptionalInt.empty();
    }

    /** Whether full opaque blocks stop the group's lights, as given, or true. */
    public boolean shadows() {
        return settings().shadows();
    }

    /** Whether the group eases its smooth lights between ticks, as given, or true. */
    public boolean smooth() {
        return settings().smooth();
    }

    /** Every setting given, over the defaults for those not given; any thread may ask. */
    final GroupSettings settings() {
        synchronized (lock) {
            return given.over(GroupSettings.defaults());
        }
    }

    /**
     * Gives the group a setting: kept here until its first light, on any thread, and handed to Luminel with it;
     * straight to Luminel after, on the client's main thread.
     */
    final AbstractLightGroup give(GroupSettings setting) {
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
     * The engine for a call placing or clearing lights, its thread checked, or null for a group whose level the client
     * is not in; the first such call hands it the settings given before.
     */
    final LightEngine placing() {
        LightEngine engine = LuminelApi.engine();
        if (outOfLevel(engine)) {
            return null;
        }
        handOver(engine);
        return engine;
    }

    /** The engine for a question about the group's lights, its thread checked, or null once its level is left. */
    final LightEngine asking() {
        LightEngine engine = LuminelApi.engine();
        return levelLeft(engine) ? null : engine;
    }

    /** Hands the engine the settings given so far, the first time only; every setting goes straight to it after. */
    final void handOver(LightEngine engine) {
        if (handedOver) {
            return;
        }
        synchronized (lock) {
            if (!handedOver) {
                handedOver = true;
                if (given != GroupSettings.none()) {
                    engine.settings(this, given);
                }
            }
        }
    }

    /** Whether the client has left the level the group was made for, for good, so its lights are never drawn. */
    private boolean levelLeft(LightEngine engine) {
        return outOfLevel(engine) && levelLeft;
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
        return getClass().getSimpleName() + "[" + owner.modId() + "]";
    }
}

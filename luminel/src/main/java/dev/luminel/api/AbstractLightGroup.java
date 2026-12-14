package dev.luminel.api;

import dev.luminel.api.engine.GroupSettings;
import dev.luminel.api.engine.LightEngine;
import java.lang.ref.WeakReference;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Lights that share settings and a lifetime. Choose a {@link LightGroup} for a stable list, a
 * {@link KeyedLightGroup} for pieces that change order or a {@link HandleLightGroup} for independent lights. Allow
 * for new group types in a default branch.
 *
 * <p>Settings apply to the whole group. Setters return the group, so you can write
 * {@code owner.newGroup(level).lease(20).shadows(false)}. Read the settings on any thread. You can also change them
 * on any thread until the first accepted placement, even an empty set, or the first light query by key. After that,
 * change settings, clear or renew on the main thread once Luminel has started. Before that first placement or query,
 * clearing and renewing do nothing.
 *
 * <p>Place and inspect lights on the client's main thread. A group bound to a level accepts placements only there.
 * See {@link LightOwner#newGroup(Object)}. Luminel currently keeps up to 65,536 lights per mod and considers
 * the nearest 4,096 for drawing. It refuses extra placements without throwing and logs the overflow once.
 * Later releases may raise these limits.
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

    /** Returns the owner that created this group. */
    public LightOwner owner() {
        return owner;
    }

    /** Whether the group was made for that level, by identity; false for a group for any level. */
    boolean madeFor(Object level) {
        return this.level != null && this.level.get() == level;
    }

    /**
     * Places a light at full strength for at least one tick, followed by a three-tick fade. The timer can wait
     * briefly while the renderer prepares a shadow for a selected flash. Falling outside the view or losing a
     * place at the cap does not delay the timer.
     *
     * <p>A flash uses the group's pose, priority and shadow settings, renews its lease and counts toward the owner's
     * limit. It has no index or key. Replacing the list or map leaves it alone. Clearing the group, letting the
     * lease expire or leaving the level ends it early. Flashes never stand in for block light. Luminel drops flashes
     * before startup.
     */
    public void flash(Light light, int ticks) {
        Objects.requireNonNull(light, "light");
        LightEngine engine = placing();
        if (engine != null) {
            engine.flash(this, light, Math.max(ticks, 1));
        }
    }

    /**
     * Removes all lights and flashes and retires their handles. Visible lights fade over three ticks. Settings
     * survive.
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

    /**
     * Sets the group's rank when lights compete for space. Defaults to {@link LightPriority#NORMAL}. Null is
     * rejected.
     */
    public AbstractLightGroup priority(LightPriority priority) {
        Objects.requireNonNull(priority, "priority");
        return give(GroupSettings.none().priority(priority));
    }

    /**
     * Interprets positions and directions in the pose's local coordinates each frame. Pass null to return to world
     * coordinates. Share one pose object across groups that exchange {@link LightKey} values on the same moving
     * object.
     *
     * <p>Sable ships carry their lamps automatically. A pose supplies the entire transform when present. Lights
     * specified in ship plot coordinates can still receive shadows from the ship's blocks.
     */
    public AbstractLightGroup follow(PoseSource pose) {
        return give(GroupSettings.none().follow(pose));
    }

    /**
     * Expires the group's lights after this many ticks without a placement or {@link #renew()}. Each set, addition,
     * handle update or flash restarts the timer. Setting the lease again replaces the duration and restarts it.
     * Values below one remove the lease. Groups start without one.
     *
     * <p>Renew from a client tick. A lamp behind the player can still light the wall in view even if the game skips
     * its renderer. At 20 ticks per second, {@code lease(20)} covers a second of play. A paused game or frozen level
     * consumes no ticks. After expiry you can place lights again.
     */
    public AbstractLightGroup lease(int ticks) {
        return give(GroupSettings.none().lease(ticks));
    }

    /** Removes the time limit as {@code lease(0)} does. The lights stay until removed or the player leaves. */
    public AbstractLightGroup noLease() {
        return give(GroupSettings.none().lease(0));
    }

    /**
     * Enables shadows where {@link LightStatus#shadows()} allows them. On by default. A lamp's own block and the
     * block being lit do not block the light. With shadows off, light can pass through walls.
     */
    public AbstractLightGroup shadows(boolean on) {
        return give(GroupSettings.none().shadows(on));
    }

    /**
     * Eases color and intensity between the last values set on successive ticks, up to one tick behind. Both the
     * group and the {@link Light#smooth(boolean) light} must opt in. Both start on. Turn smoothing off for a chase
     * or strobe. Stand-ins still need the terrain to show the emitting blocks.
     *
     * <p>Smoothing leaves facing, position, cone, reach, fades and ranking alone. For movement between ticks use
     * {@link #follow}.
     */
    public AbstractLightGroup smooth(boolean on) {
        return give(GroupSettings.none().smooth(on));
    }

    /** Restarts the current lease without replacing any lights. Does nothing without a lease. */
    public void renew() {
        if (beforeFirstLight()) {
            return;
        }
        LuminelApi.engine().renew(this);
    }

    /** Returns the configured priority, initially {@link LightPriority#NORMAL}. */
    public LightPriority priority() {
        return settings().priority();
    }

    /** Returns the pose passed to {@link #follow}, or an empty optional for world coordinates. */
    public Optional<PoseSource> pose() {
        return Optional.ofNullable(settings().pose());
    }

    /** Returns the configured duration in ticks, or empty for no lease. This stays constant as the timer runs. */
    public OptionalInt leaseTicks() {
        int ticks = settings().leaseTicks();
        return ticks > 0 ? OptionalInt.of(ticks) : OptionalInt.empty();
    }

    /** Whether the group requests shadows, regardless of renderer support. Defaults to true. */
    public boolean shadows() {
        return settings().shadows();
    }

    /** Whether the group eases changes to smooth lights. Defaults to true. */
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

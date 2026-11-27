package dev.luminel.api;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A mod's share of the lights, from {@link LuminelApi#owner(String)}: it makes the mod's groups, and clears every light
 * of the mod at once. The same mod id always gives the same owner, and clearing it leaves it in use.
 */
public final class LightOwner {
    private final String modId;
    /** Whether {@link #logMixingOnce()} has logged, and {@link #logKeyedMixingOnce()}. */
    private final AtomicBoolean mixingLogged = new AtomicBoolean();
    private final AtomicBoolean keyedMixingLogged = new AtomicBoolean();
    /** Whether {@link #logOtherLevelOnce} has logged. */
    private final AtomicBoolean otherLevelLogged = new AtomicBoolean();
    /** The groups kept for keys ({@link #groupFor}). */
    private final KeyedGroups keyed = new KeyedGroups(this);

    LightOwner(String modId) {
        this.modId = modId;
    }

    /** The id of the mod whose lights these are. */
    public String modId() {
        return modId;
    }

    /**
     * A new, empty group at normal priority, in world coordinates, with no lease. Any thread may make one and give it
     * settings until its first light; its lights, and its settings after that, belong to the client's main thread.
     */
    public LightGroup group() {
        return new LightGroup(this, null);
    }

    /**
     * A new, empty group as {@link #group()} makes, whose lights belong to that level, the client's as the mod holds
     * it (typed {@code Object}, as the API names nothing of the game's), compared by identity. It places lights only
     * while the client is in that level; Luminel clears them as the client leaves it, and from then on the group places
     * none, however often it is set. Made for an object that is not the client's level, such as an integrated server's
     * own, it places none, and the log says so once for the mod. The level is held weakly.
     */
    public LightGroup group(Object level) {
        Objects.requireNonNull(level, "level");
        Object now = LuminelApi.anyThread().level();
        if (now != null && now != level) {
            logOtherLevelOnce(level);
        }
        return new LightGroup(this, level);
    }

    /**
     * The group kept for that key, made for the level as {@link #group(Object)} makes one the first time and the same
     * while the key lives: for lights on what a mod cannot give a field, such as another mod's block entities. Keys are
     * told apart by identity, never {@code equals}, and held weakly, as is the level. Asked with another level than its
     * group's, a key's group is cleared and one made for this level; a key the game lets go has its group cleared by a
     * later call of this, {@link #keptGroup} or {@link #forget} on the main thread. Settings stay with the group, so
     * give them once or every call: a lease given every tick renews it, never stacking, and keeps the other settings. A
     * pose holding the key keeps it alive, as the group holds its pose: {@link #forget} or lease such a group. Any
     * thread may ask, but clearing a group, for another level, is the client's main thread's once the group has had a
     * light, as {@link LightGroup#clear()} says. From 0.1.0-alpha.17.
     */
    public LightGroup groupFor(Object key, Object level) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(level, "level");
        return keyed.groupFor(key, level);
    }

    /**
     * The group {@link #groupFor} keeps for that key, by identity, or null where none is kept: it never makes one, so a
     * renderer may ask each frame, without a level, and hears none once the key is forgotten. Any thread may ask. From
     * 0.1.0-alpha.17.
     */
    public LightGroup keptGroup(Object key) {
        return keyed.kept(Objects.requireNonNull(key, "key"));
    }

    /**
     * Takes the key's group away: its lights go at once, as {@link LightGroup#clear()} takes them and on the threads it
     * allows, and the next {@link #groupFor} makes a new group. Nothing happens for a key without one. From
     * 0.1.0-alpha.17.
     */
    public void forget(Object key) {
        keyed.forget(Objects.requireNonNull(key, "key"));
    }

    /**
     * Tells the log, the first time only, that a group of the mod was made for a level the client is not in: an object
     * of that class, or one forgotten since for null.
     */
    void logOtherLevelOnce(Object level) {
        if (otherLevelLogged.compareAndSet(false, true)) {
            String what = level == null ? "level since forgotten" : level.getClass().getName();
            LuminelApi.LOG.log(System.Logger.Level.WARNING, modId + " made a group of lights for a level that is not"
                + " the client's, a " + what + ": its lights are never drawn. Lights belong to the level the client is"
                + " in; this is said once for the mod.");
        }
    }

    /** Takes away every light of every group of the mod, as {@link LightGroup#clear()} does. */
    public void clear() {
        LuminelApi.engine().clear(this);
    }

    /** Tells the log, the first time only, that a group of the mod is given its lights both by add and by set. */
    void logMixingOnce() {
        if (mixingLogged.compareAndSet(false, true)) {
            LuminelApi.LOG.log(System.Logger.Level.WARNING, modId + " gives a group of its lights both one by one, by"
                + " add, and all at once, by set: set takes the places of the lights added, by index, so their"
                + " handles draw the lights set or are removed. A group is given its lights one way.");
        }
    }

    /** Tells the log, the first time only, that a group of the mod is given its lights both by key and another way. */
    void logKeyedMixingOnce() {
        if (keyedMixingLogged.compareAndSet(false, true)) {
            LuminelApi.LOG.log(System.Logger.Level.WARNING, modId + " gives a group of its lights both by key and"
                + " another way, by add or a list: each takes away the lights the other gave first, so they fade out"
                + " and in again. A group is given its lights one way.");
        }
    }

    @Override
    public String toString() {
        return "LightOwner[" + modId + "]";
    }
}

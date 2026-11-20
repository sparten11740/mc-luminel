package dev.luminel.api;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A mod's share of the lights, from {@link LuminelApi#owner(String)}: it makes the mod's groups, and clears every light
 * of the mod at once. The same mod id always gives the same owner, and clearing it leaves it in use.
 */
public final class LightOwner {
    private final String modId;
    /** Whether {@link #logMixingOnce()} has logged. */
    private final AtomicBoolean mixingLogged = new AtomicBoolean();
    /** Whether {@link #logOtherLevelOnce} has logged. */
    private final AtomicBoolean otherLevelLogged = new AtomicBoolean();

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

    @Override
    public String toString() {
        return "LightOwner[" + modId + "]";
    }
}

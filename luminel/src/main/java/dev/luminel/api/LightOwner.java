package dev.luminel.api;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A mod's share of the lights, from {@link LuminelApi#owner(String)}: it makes the mod's groups, and clears every light
 * of the mod at once. The same mod id always gives the same owner, and clearing it leaves it in use.
 */
public final class LightOwner {
    private final String modId;
    /** Whether {@link #logMixingOnce()} has logged. */
    private final AtomicBoolean mixingLogged = new AtomicBoolean();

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
        return new LightGroup(this);
    }

    /** Takes away every light of every group of the mod, as {@link LightGroup#clear()} does. */
    public void clear() {
        LuminelApi.engine().clear(this);
    }

    /** Tells the log, the first time only, that a group of the mod is given its lights both by add and by set. */
    void logMixingOnce() {
        if (mixingLogged.compareAndSet(false, true)) {
            LuminelApi.LOG.log(System.Logger.Level.WARNING, modId + " gives a group of its lights both one by one, by"
                + " add, and all at once, by set: set takes the places of the lights added, by position, so their"
                + " handles draw the lights set or are removed. A group is given its lights one way.");
        }
    }

    @Override
    public String toString() {
        return "LightOwner[" + modId + "]";
    }
}

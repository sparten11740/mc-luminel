package dev.luminel.api;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * All lights belonging to one mod ID. Get the owner once with {@link LuminelApi#owner}. Create groups for lights
 * that share a lifetime or settings. {@link #clear()} removes all the mod's lights and leaves the owner reusable.
 */
public final class LightOwner {
    private final String modId;
    /** Whether {@link #logOtherLevelOnce} has logged. */
    private final AtomicBoolean otherLevelLogged = new AtomicBoolean();
    /** The groups kept for keys ({@link #groupFor}, {@link #keyedGroupFor}). */
    private final KeptGroups kept = new KeptGroups();
    /** The group the owner's own flashes go to, with the settings every group starts with. */
    private final LightGroup flashes;

    LightOwner(String modId) {
        this.modId = modId;
        flashes = new LightGroup(this, null);
    }

    /** Returns the mod ID passed to {@link LuminelApi#owner}. */
    public String modId() {
        return modId;
    }

    /**
     * Creates an empty list group at normal priority with no lease. Leaving the level clears its lights. The next
     * set can light the new level. To prevent that, use {@link #newGroup(Object)}.
     *
     * <p>Give the group a {@link AbstractLightGroup#lease lease} or clear it before losing the last reference.
     * Otherwise lights can remain until the player leaves the level and Luminel warns once per mod.
     */
    public LightGroup newGroup() {
        return new LightGroup(this, null);
    }

    /**
     * Creates a list group tied to the given client level. Pass the level itself. Luminel holds it weakly and
     * compares by identity. A null level is rejected. A server level or a preview level produces no lights and a
     * warning once per mod.
     *
     * <p>Placements count only while the client is in that level. Switching to another level clears the lights and
     * retires the group, so late ticks cannot light the new world.
     */
    public LightGroup newGroup(Object level) {
        checkLevel(level);
        return new LightGroup(this, level);
    }

    /**
     * Creates a group whose lights keep their identity by key when pieces disappear or change order. Leaving a level
     * clears the lights. A new set can light the next level.
     */
    public <K> KeyedLightGroup<K> newKeyedGroup() {
        return new KeyedLightGroup<>(this, null);
    }

    /** Creates a keyed group tied to a client level under the same rules as {@link #newGroup(Object)}. */
    public <K> KeyedLightGroup<K> newKeyedGroup(Object level) {
        checkLevel(level);
        return new KeyedLightGroup<>(this, level);
    }

    /**
     * Creates a group for independent lights such as projectiles. Leaving a level retires its handles. Add lights
     * again to get new handles in the next level.
     */
    public HandleLightGroup newHandleGroup() {
        return new HandleLightGroup(this, null);
    }

    /** Creates a handle group tied to a client level under the same rules as {@link #newGroup(Object)}. */
    public HandleLightGroup newHandleGroup(Object level) {
        checkLevel(level);
        return new HandleLightGroup(this, level);
    }

    /** Refuses a null level, and logs once for the mod one that is not the client's. */
    private void checkLevel(Object level) {
        Objects.requireNonNull(level, "level");
        Object now = LuminelApi.anyThread().level();
        if (now != null && now != level) {
            logOtherLevelOnce(level);
        }
    }

    /**
     * Places a temporary light in world coordinates with normal priority, shadows and no lease. See
     * {@link AbstractLightGroup#flash} for timing. Clearing this owner or leaving the level ends it early.
     */
    public void flash(Light light, int ticks) {
        flashes.flash(light, ticks);
    }

    /**
     * Returns the list group for an object such as another mod's block entity. Pass the object first and its client
     * level second. Both are required. Keys are compared by identity and held weakly. Numbers, strings, enums,
     * records, UUIDs and {@link LightKey} values are rejected. A {@code BlockPos} works only when you reuse the
     * same instance. A new object with identical coordinates gets a new group.
     *
     * <p>Reapply settings each time, for example {@code owner.groupFor(entity, level).lease(20).set(lights)}. The
     * next lookup creates a fresh group after lease expiry, a level change or {@link #forget}. Changing levels
     * clears the old group, so do that on the main thread. Other lookups can run on any thread.
     *
     * <p>A later lookup or removal on the main thread clears groups whose keys were collected. A pose can keep a key
     * alive, so use a lease or forget the object explicitly. The same object can also have a
     * {@link #keyedGroupFor keyed group}.
     */
    public LightGroup groupFor(Object key, Object level) {
        KeptGroups.check(key);
        Objects.requireNonNull(level, "level");
        return kept.groupFor(key, level, LightGroup.class, this::newGroup);
    }

    /**
     * Returns the keyed group for an object under the rules of {@link #groupFor}. The first argument identifies the
     * group. The keys of type {@code K} in each map identify individual lights within it. Keep that type consistent
     * across calls.
     */
    @SuppressWarnings("unchecked")
    public <K> KeyedLightGroup<K> keyedGroupFor(Object key, Object level) {
        KeptGroups.check(key);
        Objects.requireNonNull(level, "level");
        return kept.groupFor(key, level, KeyedLightGroup.class, this::newKeyedGroup);
    }

    /**
     * Looks up the list group by object identity without creating one. Returns empty if absent. Any thread
     * may ask with a valid {@link #groupFor} key.
     */
    public Optional<LightGroup> existingGroup(Object key) {
        return Optional.ofNullable(kept.kept(KeptGroups.check(key), LightGroup.class));
    }

    /**
     * Looks up the keyed group as {@link #existingGroup} does for lists. Returns empty if absent. Use the original
     * key type for the lights. This lookup cannot check it.
     */
    @SuppressWarnings("unchecked")
    public <K> Optional<KeyedLightGroup<K>> existingKeyedGroup(Object key) {
        return Optional.ofNullable(kept.kept(KeptGroups.check(key), KeyedLightGroup.class));
    }

    /**
     * Clears and releases both groups held for this object. Missing groups are harmless. Use the same key as
     * {@link #groupFor} and follow the thread rules of {@link AbstractLightGroup#clear}.
     */
    public void forget(Object key) {
        kept.forget(KeptGroups.check(key));
    }

    /** Lets go of a kept group whose lease ran out, so nothing holds its key. */
    void leaseRanOut(AbstractLightGroup group) {
        kept.letGo(group);
    }

    /** Lets go of the kept groups made for another level than {@code now}, as the client left theirs. */
    void levelLeft(Object now) {
        kept.letGoOutside(now);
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

    /**
     * Tells Luminel whether this mod marks full-bright artwork. Defaults to false. Any thread can change it. While
     * any mod opts in, a supporting renderer preserves opaque pixels marked with
     * {@link LuminelApi#FULL_BRIGHT_ALPHA}. Check {@link LightStatus#keepsFullBright()} each frame.
     */
    public void marksFullBright(boolean marks) {
        LuminelApi.anyThread().marksFullBright(this, marks);
    }

    /**
     * Removes this mod's lights and flashes from all groups. Call on the main thread. See
     * {@link AbstractLightGroup#clear}.
     */
    public void clear() {
        LuminelApi.engine().clear(this);
    }

    @Override
    public String toString() {
        return "LightOwner[" + modId + "]";
    }
}

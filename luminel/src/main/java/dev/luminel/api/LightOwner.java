package dev.luminel.api;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A mod's share of the lights, from {@link LuminelApi#owner(String)}: it makes the mod's groups, given as a list
 * ({@link #newGroup()}), by key ({@link #newKeyedGroup()}) or by handles ({@link #newHandleGroup()}), flashes a light
 * ({@link #flash}), says whether the mod marks art full-bright ({@link #marksFullBright}) and clears every light of
 * the mod at once. The same mod id always gives the same owner, and clearing it leaves it in use.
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

    /** The id of the mod whose lights these are. */
    public String modId() {
        return modId;
    }

    /**
     * A new, empty group given its lights as a list, at normal priority, in world coordinates, with no lease. Any
     * thread may make one and give it settings until its first light; its lights, and its settings after that, belong
     * to the client's main thread. A group the mod lets go while it still has lights and no lease keeps them until the
     * level is left, which the log says once for the mod, so clear it first or lease it.
     */
    public LightGroup newGroup() {
        return new LightGroup(this, null);
    }

    /**
     * A new, empty group as {@link #newGroup()} makes, whose lights belong to that level, the client's as the mod
     * holds it (typed {@code Object}, as the API names nothing of the game's), compared by identity. It places lights
     * only while the client is in that level; Luminel clears them as the client leaves it, and from then on the group
     * places none, however often it is set. Made for an object that is not the client's level, such as an integrated
     * server's own, it places none, and the log says so once for the mod. The level is held weakly.
     */
    public LightGroup newGroup(Object level) {
        checkLevel(level);
        return new LightGroup(this, level);
    }

    /**
     * A new, empty group whose lights are kept by keys of type {@code K}, with the settings and threads
     * {@link #newGroup()} gives: for lights that come and go mid-list or pass between groups.
     */
    public <K> KeyedLightGroup<K> newKeyedGroup() {
        return new KeyedLightGroup<>(this, null);
    }

    /** A new, empty group kept by key, its lights belonging to that level as {@link #newGroup(Object)} says. */
    public <K> KeyedLightGroup<K> newKeyedGroup(Object level) {
        checkLevel(level);
        return new KeyedLightGroup<>(this, level);
    }

    /**
     * A new, empty group whose lights are placed one by one with handles, with the settings and threads
     * {@link #newGroup()} gives: for lights that each live a life of their own.
     */
    public HandleLightGroup newHandleGroup() {
        return new HandleLightGroup(this, null);
    }

    /** A new, empty group given its lights by handles, belonging to that level as {@link #newGroup(Object)} says. */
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
     * Lights a light for a moment, as {@link AbstractLightGroup#flash} does, in a group of the owner's own: in world
     * coordinates, at normal priority, with shadows and no lease, so it goes as its ticks run out, the owner is cleared
     * or the level is left.
     */
    public void flash(Light light, int ticks) {
        flashes.flash(light, ticks);
    }

    /**
     * The group kept for that key, made for the level as {@link #newGroup(Object)} makes one the first time and the
     * same while the key lives: for lights on what a mod cannot give a field, such as another mod's block entities.
     * Keys are told apart by identity, never {@code equals}, and held weakly, as is the level, so the key is the object
     * the light belongs to, the block entity or entity itself: a value, such as a number, string, enum, record, UUID or
     * {@link LightKey}, is refused. Asked with another level than its group's, a key's group is cleared and one made
     * for this level; a key the game lets go has its group cleared by a later call of this, {@link #existingGroup} or
     * {@link #forget} on the main thread.
     *
     * <p>Once its lease runs out or the client leaves its level, Luminel lets the group go, so nothing it holds, a pose
     * holding the key say, keeps the key alive, and the next call makes a new group. So give its settings on every
     * call, as {@code owner.groupFor(key, level).lease(20).set(lights)}: a lease given again renews it, never
     * stacking, and keeps the other settings. A key holds one group of each kind, this and {@link #keyedGroupFor},
     * side by side. Any thread may ask, but clearing a group, for another level, is the client's main thread's once the
     * group has had a light, as {@link AbstractLightGroup#clear()} says.
     */
    public LightGroup groupFor(Object key, Object level) {
        KeptGroups.check(key);
        Objects.requireNonNull(level, "level");
        return kept.groupFor(key, level, LightGroup.class, this::newGroup);
    }

    /**
     * The group kept by key for that key as {@link #groupFor} keeps one, beside any group by list the key holds, typed
     * as the caller asks.
     */
    @SuppressWarnings("unchecked")
    public <K> KeyedLightGroup<K> keyedGroupFor(Object key, Object level) {
        KeptGroups.check(key);
        Objects.requireNonNull(level, "level");
        return kept.groupFor(key, level, KeyedLightGroup.class, this::newKeyedGroup);
    }

    /**
     * The group {@link #groupFor} keeps for that key, by identity, or empty where none is kept: it never makes one, so
     * a renderer may ask each frame, without a level, and hears none once the key is forgotten or its group let go.
     * Any thread may ask; a value is refused, as {@code groupFor} refuses it.
     */
    public Optional<LightGroup> existingGroup(Object key) {
        return Optional.ofNullable(kept.kept(KeptGroups.check(key), LightGroup.class));
    }

    /**
     * The group {@link #keyedGroupFor} keeps for that key, as {@link #existingGroup} answers for the others. Its key
     * type is not checked: ask with the one the group was made with.
     */
    @SuppressWarnings("unchecked")
    public <K> Optional<KeyedLightGroup<K>> existingKeyedGroup(Object key) {
        return Optional.ofNullable(kept.kept(KeptGroups.check(key), KeyedLightGroup.class));
    }

    /**
     * Takes the key's groups away, of both kinds: their lights go at once, as {@link AbstractLightGroup#clear()} takes
     * them and on the threads it allows, and the next {@link #groupFor} or {@link #keyedGroupFor} makes a new group.
     * Nothing happens for a key without one; a value is refused, as {@code groupFor} refuses it.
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
     * Says whether the mod draws surfaces marked full-bright: art it draws at full brightness with a solid or cutout
     * render type, its alpha in the picture {@link LuminelApi#FULL_BRIGHT_ALPHA}, which Luminel's renderer then leaves
     * as drawn instead of lighting it, wherever {@link LightStatus#keepsFullBright()} holds. Luminel honours the mark
     * only while some mod says true, so a stray pixel at that alpha is lit as any other on a client without such a mod.
     * False until said; any thread may call it, at any time.
     */
    public void marksFullBright(boolean marks) {
        LuminelApi.anyThread().marksFullBright(this, marks);
    }

    /** Takes away every light and flash of every group of the mod, as {@link AbstractLightGroup#clear()} does. */
    public void clear() {
        LuminelApi.engine().clear(this);
    }

    @Override
    public String toString() {
        return "LightOwner[" + modId + "]";
    }
}

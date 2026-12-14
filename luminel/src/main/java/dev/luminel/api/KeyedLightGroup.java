package dev.luminel.api;

import dev.luminel.api.engine.GroupSettings;
import dev.luminel.api.engine.LightEngine;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A group whose lights are kept by keys of the mod's, of type {@code K} ({@link #set}), or by where each lies
 * ({@link LightKey#byPlace}), and asked after by key ({@link #visibility}, {@link #state}): for lights that come and go
 * mid-list, or pass between groups sharing keys ({@link #shareKeys}). Its settings and the threads it may be called on
 * are those every group has ({@link AbstractLightGroup}); asking by key before its first light counts as that light
 * for the threads. An {@code int} given to a question of an {@code Integer}-keyed group is a key, never an index.
 */
public final class KeyedLightGroup<K> extends AbstractLightGroup {
    /** Whether lights lying alike in one set by place have been logged, which is done once for the group. */
    private final AtomicBoolean alikeLogged = new AtomicBoolean();

    /** A group of the owner's, its lights belonging to that level, or to whichever the client is in for null. */
    KeyedLightGroup(LightOwner owner, Object level) {
        super(owner, level);
    }

    /**
     * Makes the group's lights exactly these, each kept by its key whatever the map's order: a key given again keeps
     * its light, with its place, fade, stand-in blocks and shadow, taking the new value as {@link LightHandle#set}
     * would, eased while the group and the light are smooth ({@link #smooth}); a new key fades in, a key left out is
     * taken away, fading out, and an empty map clears the group. It renews the lease, as every call placing a light
     * does. Keys compare by {@code equals}, so give values that never change, such as a block's packed position, a
     * record, or where the light lies ({@link LightKey#byPlace}); a key whose hash changes after it is set is logged
     * once for the mod.
     *
     * <p>A light taken away, left out here, cleared, or by its owner or lease, stays its key's while it fades out, and
     * at least until the next frame however many ticks pass: setting the key again then, here or, where both
     * {@link #shareKeys share keys}, in another of the owner's groups alike in shadows and pose, continues that light
     * ({@link #continued}). A light another group holds is never taken from it, and leaving the level keeps none.
     *
     * <p>It costs one look-up a key beside what {@link LightGroup#set} costs. A null map, key or light is refused,
     * changing nothing, and so is a map holding keys equal to one another, as an {@code IdentityHashMap} may.
     */
    public void set(Map<? extends K, ? extends Light> lights) {
        Objects.requireNonNull(lights, "lights");
        lights.forEach(this::checkKeyed);
        Map<? extends K, ? extends Light> byKey = Map.copyOf(lights);
        LightEngine engine = placing();
        if (engine != null) {
            engine.set(this, byKey);
        }
    }

    /** Refuses a null key or light given by key, and logs once a place keyed twice ({@link LightKey#byPlace}). */
    private void checkKeyed(Object key, Light light) {
        Objects.requireNonNull(key, "a key of those given");
        Objects.requireNonNull(light, "the light of a key given");
        if (key instanceof LightKey place && place.alike() && alikeLogged.compareAndSet(false, true)) {
            LuminelApi.LOG.log(System.Logger.Level.WARNING, owner().modId() + " set a group of its lights by place"
                + " with two lying alike, at " + place + ": two lights at one place light it as brightly as both, most"
                + " likely a mistake. Luminel keeps each, told apart by their order; this is said once for the group.");
        }
    }

    /** Whether the group's light for that key is drawn in this frame: {@code visibility(key) > 0}. */
    public boolean drawn(K key) {
        return visibility(key) > 0;
    }

    /**
     * How visible the light is this frame, from 0 to 1: 1 when drawn whole, 0 when not drawn. That is the group's light
     * for that key, as {@link LightHandle#visibility()} says, or where the group holds none, the light waiting under
     * the key that its next {@link #set} would continue, so a fallback drawn at {@code 1 - visibility(key)} meets a
     * light another group let go; 0 where neither is drawn, and for a key the group has never set, which
     * {@code state(key) == NONE} tells apart. Asked before the group's first light, it hands Luminel the settings
     * given, as that light would.
     */
    public float visibility(K key) {
        LightEngine engine = asking(key);
        return engine == null ? 0F : engine.visibility(this, key);
    }

    /**
     * How the group's light for that key fared in the last frame drawn ({@link LightState}), for logs, checks and a
     * mod's own level of detail: a fallback is drawn by {@link #visibility}, never by this. Asked before the group's
     * first light, it hands Luminel the settings given, as {@code visibility} does.
     */
    public LightState state(K key) {
        LightEngine engine = asking(key);
        return engine == null ? LightState.OTHER_LEVEL : engine.state(this, key);
    }

    /**
     * Whether the group's light for that key was in sight in the last frame drawn: the box round its reach lay partly
     * in the camera's view, walls aside. Lights in sight rank first at the cap, so a mod lowering its detail counts
     * only those past the cap ({@link #state}). False where that frame didn't weigh it against the others: new, not
     * drawable, set aside, or none. Asked before the group's first light, it hands Luminel the settings given, as
     * {@code state} does.
     */
    public boolean inSight(K key) {
        LightEngine engine = asking(key);
        return engine != null && engine.inSight(this, key);
    }

    /**
     * The engine for a question by key, a null key refused, handed the settings given before as the group's first
     * light would hand them; null once its level is left.
     */
    private LightEngine asking(Object key) {
        Objects.requireNonNull(key, "key");
        LightEngine engine = asking();
        if (engine != null) {
            handOver(engine);
        }
        return engine;
    }

    /**
     * Whether the group's last {@link #set} took its light for that key from those waiting under it, continuing a
     * light taken away, here or in a group sharing keys, rather than lighting a new one; false where the group holds
     * no light for the key, once another set follows, and once its level is left. Asked before the group's first
     * light, it hands Luminel the settings given, as {@code state} does.
     */
    public boolean continued(K key) {
        LightEngine engine = asking(key);
        return engine != null && engine.continued(this, key);
    }

    /**
     * Sets whether lights the group takes away by key may be continued by the owner's other groups sharing keys, and
     * the group may continue theirs, as {@link #set} says, so a light passed from one to another in a tick keeps its
     * fade, stand-in blocks and shadow; a light passes only between groups alike in shadows and in following a pose or
     * not, and by place ({@link LightKey}) only under the same pose object, as a place on one moving thing is not one
     * on another: a key of the mod's own naming the thing, such as {@code record Aboard(UUID thing, LightKey at)},
     * passes lights between poses.
     *
     * <p>Sharing is off by default. Unrelated groups can reuse a key. If either group keeps its keys private,
     * Luminel warns once per mod when the new light and the one waiting under that key share a block in the same
     * coordinate space. If both groups share keys, Luminel warns separately when their settings prevent a handoff.
     */
    public KeyedLightGroup<K> shareKeys(boolean on) {
        give(GroupSettings.none().shareKeys(on));
        return this;
    }

    /** Whether the group shares keys with the owner's other groups, as given, or false. */
    public boolean shareKeys() {
        return settings().shareKeys();
    }

    @Override
    public KeyedLightGroup<K> priority(LightPriority priority) {
        super.priority(priority);
        return this;
    }

    @Override
    public KeyedLightGroup<K> follow(PoseSource pose) {
        super.follow(pose);
        return this;
    }

    @Override
    public KeyedLightGroup<K> lease(int ticks) {
        super.lease(ticks);
        return this;
    }

    @Override
    public KeyedLightGroup<K> noLease() {
        super.noLease();
        return this;
    }

    @Override
    public KeyedLightGroup<K> shadows(boolean on) {
        super.shadows(on);
        return this;
    }

    @Override
    public KeyedLightGroup<K> smooth(boolean on) {
        super.smooth(on);
        return this;
    }
}

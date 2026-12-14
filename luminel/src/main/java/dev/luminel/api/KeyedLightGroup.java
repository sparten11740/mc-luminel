package dev.luminel.api;

import dev.luminel.api.engine.GroupSettings;
import dev.luminel.api.engine.LightEngine;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Lights identified by stable keys of type {@code K}. Use your own keys for moving lights or
 * {@link LightKey#byPlace} for fixed pieces. In an integer-keyed group, an integer always names a key.
 *
 * <p>Keys must be non-null. The first query by key, even for a missing light, has the same effect on settings as the
 * first placement. See {@link AbstractLightGroup} for thread rules.
 */
public final class KeyedLightGroup<K> extends AbstractLightGroup {
    /** Whether lights lying alike in one set by place have been logged, which is done once for the group. */
    private final AtomicBoolean alikeLogged = new AtomicBoolean();

    /** A group of the owner's, its lights belonging to that level, or to whichever the client is in for null. */
    KeyedLightGroup(LightOwner owner, Object level) {
        super(owner, level);
    }

    /**
     * Replaces the keyed lights and renews the lease. Map order is immaterial. A retained key updates in place with
     * its fade, stand-in blocks and shadow intact. A new light fades in. Omitted lights fade out. An empty map
     * leaves flashes running. Use {@link #clear()} to remove those too.
     *
     * <p>Use immutable keys with stable equality and hash codes, such as packed positions or records. A changed hash
     * can trigger a warning once per mod. Null maps, keys and lights, and distinct keys equal under {@code equals}
     * in an identity map, are rejected before the group changes.
     *
     * <p>A removed light waits under its key while fading and at least until the next frame, even after a clear or
     * lease expiry. Set the key again here or in a compatible {@link #shareKeys(boolean) sharing group} to continue
     * it. A light still held by another group stays there. Leaving the level ends all handoffs.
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

    /** Whether {@code visibility(key) > 0}, including a light waiting under the key. */
    public boolean drawn(K key) {
        return visibility(key) > 0;
    }

    /**
     * Returns the fade from 0 to 1 for the current light or the waiting light a new set would continue. Returns 0 if
     * neither is visible. Draw a fallback at {@code 1 - visibility(key)}. See {@link LightHandle#visibility()}.
     */
    public float visibility(K key) {
        LightEngine engine = asking(key);
        return engine == null ? 0F : engine.visibility(this, key);
    }

    /**
     * Returns the last frame's result for this key, including {@link LightState#WAITING_UNDER_KEY} during a handoff.
     * After leaving a bound level this returns {@link LightState#OTHER_LEVEL}. Use {@link #visibility} to blend a
     * fallback.
     */
    public LightState state(K key) {
        LightEngine engine = asking(key);
        return engine == null ? LightState.OTHER_LEVEL : engine.state(this, key);
    }

    /**
     * Whether this light's reach intersected the view when ranked last frame. Ignores walls. See
     * {@link LightHandle#inSight()}.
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
     * Whether the last set picked up a waiting light under this key, here or from another group. A subsequent set
     * replaces this result. Returns false for a missing light or a level the player has left.
     */
    public boolean continued(K key) {
        LightEngine engine = asking(key);
        return engine != null && engine.continued(this, key);
    }

    /**
     * Lets this owner's groups pass a light between them without restarting its fade, block replacement or shadow.
     * Both groups must opt in, agree on shadows and either both follow a pose or both use world coordinates. A
     * {@link LightKey} also needs the same pose object. For a transfer between different poses, use your own key,
     * such as {@code record Aboard(UUID thing, LightKey at)}.
     *
     * <p>Keys are private by default. Unrelated groups can reuse them. When sharing, give each light a key unique
     * across your mod and keep that key as the light moves between groups.
     *
     * <p>If either group keeps its keys private, Luminel warns once per mod when one group omits a key from
     * {@link #set} and another reuses it while the old light is waiting. The lights must share a block in the same
     * coordinate space. Lights removed by {@link #clear()} or {@link LightOwner#forget} do not trigger this warning.
     * If both groups share keys, Luminel warns separately when their settings prevent a handoff.
     */
    public KeyedLightGroup<K> shareKeys(boolean on) {
        give(GroupSettings.none().shareKeys(on));
        return this;
    }

    /** Whether this group opts into transfers with other groups of the same owner. Defaults to false. */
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

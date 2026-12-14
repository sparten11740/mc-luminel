package dev.luminel.api.engine;

import dev.luminel.api.AbstractLightGroup;
import dev.luminel.api.HandleLightGroup;
import dev.luminel.api.KeyedLightGroup;
import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightState;
import dev.luminel.api.LightStatus;
import dev.luminel.api.LitFrame;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Internal destination for calls from owners, groups and handles. Before {@link EngineSide#start} the API buffers
 * state. Afterwards the engine receives validated requests on the main thread. Status, current level, full-bright
 * marks and drawing registrations can be accessed from any thread.
 */
public interface LightEngine {
    /** Associates a new handle with a light and restarts the group's lease. */
    void add(HandleLightGroup group, LightHandle handle, Light light);

    /** Updates a live handle and renews its group. Ignores removed handles. */
    void set(LightHandle handle, Light light);

    /** Replaces indexed lights in list order and renews the lease. Keeps flashes. */
    void set(LightGroup group, List<? extends Light> lights);

    /**
     * Replaces keyed lights from an immutable map, continues eligible waiting lights and renews the lease. Keeps
     * flashes.
     */
    void set(KeyedLightGroup<?> group, Map<?, ? extends Light> lights);

    /** Renews the group and places a flash. See {@link AbstractLightGroup#flash} for timing. */
    void flash(AbstractLightGroup group, Light light, int ticks);

    /** Returns the handle's current value or null after removal. */
    Light light(LightHandle handle);

    /** Removes a live light. Repeated calls have no effect. */
    void remove(LightHandle handle);

    /** Returns the fade for this frame from 0 to 1, or 0 for a removed handle. */
    float visibility(LightHandle handle);

    /** Returns the last frame's result or {@link LightState#NONE} after removal. */
    LightState state(LightHandle handle);

    /** Whether the light competed for a place in view last frame. */
    boolean inSight(LightHandle handle);

    /** Returns the current fade for the indexed light, or 0 if absent. */
    float visibility(LightGroup group, int index);

    /** Returns the indexed light's last result or {@link LightState#NONE}. The group handles level mismatches. */
    LightState state(LightGroup group, int index);

    /** Whether the indexed light competed for a place in view last frame. False for a missing index. */
    boolean inSight(LightGroup group, int index);

    /**
     * Returns the fade of the current light or a waiting light eligible for continuation. Returns 0 if neither
     * draws.
     */
    float visibility(KeyedLightGroup<?> group, Object key);

    /** Whether the last set continued a waiting light under this key. */
    boolean continued(KeyedLightGroup<?> group, Object key);

    /** Returns the keyed light's last result, including eligible handoffs. The group handles level mismatches. */
    LightState state(KeyedLightGroup<?> group, Object key);

    /** Whether the keyed light competed for a place in view last frame. False for a missing key. */
    boolean inSight(KeyedLightGroup<?> group, Object key);

    /** Whether removal, clearing, lease expiry or a level change has retired this handle. */
    boolean removed(LightHandle handle);

    /** Removes all lights and flashes in the group. */
    void clear(AbstractLightGroup group);

    /** Clears every group belonging to the owner. */
    void clear(LightOwner owner);

    /** Restarts an existing lease. Has no effect on a group without one. */
    void renew(AbstractLightGroup group);

    /** Applies the specified fields and keeps earlier values for omitted fields. */
    void settings(AbstractLightGroup group, GroupSettings given);

    /** Returns the current renderer capabilities. */
    LightStatus status();

    /** Records this owner's choice. Any owner opting in can enable full-bright marks. */
    void marksFullBright(LightOwner owner, boolean marks);

    /** Returns the client level for identity checks, or null outside a level. */
    Object level();

    /** Registers a drawing for frames with an after-lights pass. */
    void afterLights(Consumer<LitFrame> drawing);

    /** Whether the drawing remains registered, regardless of pass availability. */
    boolean callsAfterLights(Consumer<LitFrame> drawing);

    /** Unregisters the drawing if present. */
    void stopAfterLights(Consumer<LitFrame> drawing);
}

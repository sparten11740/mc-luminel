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
 * Luminel's side of the API, which owners, groups and handles hand their calls to: what keeps them until
 * {@link EngineSide#start}, then Luminel's registry. Calls come with their arguments checked and on the client's main
 * thread, except {@link #status()}, {@link #level()}, {@link #marksFullBright} and those for the drawings after the
 * lights, which come on any thread.
 */
public interface LightEngine {
    /** Places a light in the group, known from now on by its new handle, and starts the group's lease over. */
    void add(HandleLightGroup group, LightHandle handle, Light light);

    /** Replaces the light of the handle and starts its group's lease over; nothing happens if it is removed. */
    void set(LightHandle handle, Light light);

    /** Makes the group's lights exactly these, matched by index, and starts its lease over. */
    void set(LightGroup group, List<? extends Light> lights);

    /**
     * Makes the group's lights exactly these, each kept by its key, a new key continuing a light waiting under it, and
     * starts its lease over; the map is an immutable copy.
     */
    void set(KeyedLightGroup<?> group, Map<?, ? extends Light> lights);

    /**
     * Lights a light with no handle, whole, for that many ticks from the first frame drawing it, then fades it out,
     * and starts the group's lease over.
     */
    void flash(AbstractLightGroup group, Light light, int ticks);

    /** The light the handle draws now, or null once it is removed. */
    Light light(LightHandle handle);

    /** Takes the light of the handle away; nothing happens if it is removed already. */
    void remove(LightHandle handle);

    /**
     * How visible the handle's light is in the frame being drawn, known while the mods' renderers run, before the
     * frame's lights are chosen: 1 when drawn whole, 0 where it is not drawn or is removed.
     */
    float visibility(LightHandle handle);

    /** How the handle's light fared in the last frame drawn, {@link LightState#NONE} once it is removed. */
    LightState state(LightHandle handle);

    /** Whether the last frame drawn weighed the handle's light with the box round its reach in the camera's view. */
    boolean inSight(LightHandle handle);

    /** How visible the group's light at that index is in the frame being drawn, or 0. */
    float visibility(LightGroup group, int index);

    /**
     * How the group's light at that index fared in the last frame drawn, {@link LightState#NONE} where it has none;
     * never {@link LightState#OTHER_LEVEL}, which the group answers itself.
     */
    LightState state(LightGroup group, int index);

    /**
     * Whether the last frame drawn weighed the group's light at that index against the others with the box round its
     * reach in the camera's view; false where it has none.
     */
    boolean inSight(LightGroup group, int index);

    /**
     * How visible the group's light for that key is in the frame being drawn, or, where it holds none, the light
     * waiting under the key that its next set would continue; 0 where neither is drawn.
     */
    float visibility(KeyedLightGroup<?> group, Object key);

    /** Whether the group's last set took its light for that key from those waiting under it. */
    boolean continued(KeyedLightGroup<?> group, Object key);

    /**
     * How the group's light for that key fared in the last frame drawn, or where it holds none, whether one waits under
     * the key that its next set would continue; never {@link LightState#OTHER_LEVEL}, which the group answers itself.
     */
    LightState state(KeyedLightGroup<?> group, Object key);

    /**
     * Whether the last frame drawn weighed the group's light for that key against the others with the box round its
     * reach in the camera's view; false where it holds none.
     */
    boolean inSight(KeyedLightGroup<?> group, Object key);

    /** Whether the light of the handle is gone: removed, cleared, its lease run out or its level left. */
    boolean removed(LightHandle handle);

    /** Takes every light of the group away. */
    void clear(AbstractLightGroup group);

    /** Takes every light of the owner's groups away. */
    void clear(LightOwner owner);

    /** Starts the group's lease over; nothing happens if it has none. */
    void renew(AbstractLightGroup group);

    /** Gives the group the settings given, leaving those it does not give as they are. */
    void settings(AbstractLightGroup group, GroupSettings given);

    /** What Luminel can do at the moment; asked from any thread. */
    LightStatus status();

    /** Notes whether the owner's mod draws pixels marked full-bright, which the frames honour while any does. */
    void marksFullBright(LightOwner owner, boolean marks);

    /**
     * The level the client is in now, by its object, or null outside one, which a group made for a level
     * ({@link LightOwner#newGroup(Object)}) is compared with; asked from any thread.
     */
    Object level();

    /** Has that called each frame once Luminel's own renderer has laid its light; handed over on any thread. */
    void afterLights(Consumer<LitFrame> drawing);

    /** Whether that, handed to {@link #afterLights}, is still called: neither dropped for throwing nor stopped. */
    boolean callsAfterLights(Consumer<LitFrame> drawing);

    /** Stops calling that after the lights; nothing happens if it is not called. */
    void stopAfterLights(Consumer<LitFrame> drawing);
}

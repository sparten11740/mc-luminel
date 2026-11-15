package dev.luminel.playtest;

import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LuminelApi;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The lights a play test has placed, each by a name its script chose, in a group of a test owner's own, placed through
 * the public API as any mod's are: the script adds, moves and removes them by name, and reads back what it placed.
 */
final class ScriptLights {
    /** The mod id the play tests place their lights as, apart from the command's test lights and every mod's. */
    static final String OWNER = "luminel-test";

    /** A light placed: its handle and the light it was last set to. */
    private record Placed(LightHandle handle, Light light) {
    }

    /** The lights by name, in the order first placed; a name whose handle is removed is forgotten when next asked. */
    private final Map<String, Placed> placed = new LinkedHashMap<>();
    /** The test owner's group, made on the client's main thread the first time a light is placed. */
    private LightGroup group;

    /** Places a light by that name, or sets the light already placed by it to this one. */
    void put(String name, Light light) {
        Placed before = live(name);
        LightHandle handle = before == null ? group().add(light) : before.handle();
        if (before != null) {
            handle.set(light);
        }
        placed.put(name, new Placed(handle, light));
    }

    /** The light placed by that name, or null when there is none: leaving a level takes every light away. */
    Light get(String name) {
        Placed light = live(name);
        return light == null ? null : light.light();
    }

    /** Takes the light placed by that name away, fading out where it was drawn; whether there was one. */
    boolean remove(String name) {
        Placed light = live(name);
        if (light == null) {
            return false;
        }
        light.handle().remove();
        placed.remove(name);
        return true;
    }

    /** Takes every light placed away; how many were still there. */
    int clear() {
        int count = lights().size();
        if (group != null) {
            group.clear();
        }
        placed.clear();
        return count;
    }

    /** The lights still placed, by name, in the order first placed. */
    Map<String, Light> lights() {
        placed.values().removeIf(light -> light.handle().removed());
        Map<String, Light> lights = new LinkedHashMap<>();
        placed.forEach((name, light) -> lights.put(name, light.light()));
        return lights;
    }

    /** The light placed by that name while its handle stands, forgetting it once removed. */
    private Placed live(String name) {
        Placed light = placed.get(name);
        if (light != null && light.handle().removed()) {
            placed.remove(name);
            return null;
        }
        return light;
    }

    private LightGroup group() {
        if (group == null) {
            group = LuminelApi.owner(OWNER).group();
        }
        return group;
    }
}

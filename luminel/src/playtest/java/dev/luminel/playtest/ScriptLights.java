package dev.luminel.playtest;

import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PoseSource;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The lights a play test has placed, each by a name its script chose, in a group of a test owner's own, placed through
 * the public API as any mod's are: the script adds, moves and removes them by name, and reads back what it placed.
 */
final class ScriptLights {
    /** The mod id the play tests place their lights as, apart from the command's test lights and every mod's. */
    static final String OWNER = "luminel-test";

    /** The lights' handles by name, in the order first placed; a removed handle's name is forgotten when next asked. */
    private final Map<String, LightHandle> placed = new LinkedHashMap<>();
    /** The test owner's group, made on the client's main thread the first time a light is placed. */
    private LightGroup group;

    /** Places a light by that name, or sets the light already placed by it to this one. */
    void put(String name, Light light) {
        LightHandle before = live(name);
        if (before == null) {
            placed.put(name, group().add(light));
        } else {
            before.set(light);
        }
    }

    /** The light placed by that name, or null when there is none: leaving a level takes every light away. */
    Light get(String name) {
        LightHandle handle = live(name);
        return handle == null ? null : handle.light();
    }

    /** Takes the light placed by that name away, fading out where it was drawn; whether there was one. */
    boolean remove(String name) {
        LightHandle handle = live(name);
        if (handle == null) {
            return false;
        }
        handle.remove();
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

    /** Eases the colour and intensity of the lights between ticks, as groups do unless told not to, or not. */
    void smooth(boolean on) {
        group().smooth(on);
    }

    /** Has the lights move with the pose given, read as its own coordinates, or stay in the world's for null. */
    void follow(PoseSource pose) {
        group().follow(pose);
    }

    /** The lights still placed, by name, in the order first placed. */
    Map<String, Light> lights() {
        placed.values().removeIf(LightHandle::removed);
        Map<String, Light> lights = new LinkedHashMap<>();
        placed.forEach((name, handle) -> lights.put(name, handle.light()));
        return lights;
    }

    /** The handle of the light placed by that name, or null when there is none. */
    LightHandle handle(String name) {
        return live(name);
    }

    /** The handle of the light placed by that name while it stands, forgetting it once removed. */
    private LightHandle live(String name) {
        LightHandle handle = placed.get(name);
        if (handle != null && handle.removed()) {
            placed.remove(name);
            return null;
        }
        return handle;
    }

    private LightGroup group() {
        if (group == null) {
            group = LuminelApi.owner(OWNER).group();
        }
        return group;
    }
}

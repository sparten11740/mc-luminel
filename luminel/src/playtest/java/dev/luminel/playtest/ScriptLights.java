package dev.luminel.playtest;

import dev.luminel.api.AbstractLightGroup;
import dev.luminel.api.HandleLightGroup;
import dev.luminel.api.KeyedLightGroup;
import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightKey;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PoseSource;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The lights a play test places, each by a name its script chose, as a test owner through the public API: one by one
 * with handles, or in one of two groups given their lights at once, by key, by index or by place as a mod gives them.
 */
final class ScriptLights {
    /** The mod id the play tests place their lights as, apart from the command's test lights and every mod's. */
    static final String OWNER = "luminel-test";
    /** The names of the two groups given their lights at once. */
    static final List<String> SET_GROUPS = List.of("a", "b");

    /** The lights' handles by name, in the order first placed; a removed handle's name is forgotten when next asked. */
    private final Map<String, LightHandle> placed = new LinkedHashMap<>();
    /** The test owner's group of lights placed one by one, made on the client's main thread with its first light. */
    private HandleLightGroup group;
    /**
     * The two groups given their lights at once, by name, each as a keyed group sharing keys and a group by index, with
     * the lights each holds by name.
     */
    private final Map<String, KeyedLightGroup<Object>> keyedSets = new LinkedHashMap<>();
    private final Map<String, LightGroup> listSets = new LinkedHashMap<>();
    private final Map<String, TreeMap<String, Light>> setLights = new LinkedHashMap<>();
    /** How the two give their lights: by key, the light's name, as lists in the order of the names, or by place. */
    private Way way = Way.KEY;

    /** A way the two groups give their lights at once. */
    enum Way {
        KEY, ORDER, PLACE
    }

    ScriptLights() {
        for (String name : SET_GROUPS) {
            keyedSets.put(name, LuminelApi.owner(OWNER).newKeyedGroup().shareKeys(true));
            listSets.put(name, LuminelApi.owner(OWNER).newGroup());
            setLights.put(name, new TreeMap<>());
        }
    }

    /** Places a light by that name one by one, or sets the light already placed by it so to this one. */
    void put(String name, Light light) {
        LightHandle before = live(name);
        if (before == null) {
            leaveSetGroups(name);
            placed.put(name, group().add(light));
        } else {
            before.set(light);
        }
    }

    /**
     * Places a light by that name in that one of the two groups given their lights at once, taking it from wherever
     * else it is first, the other group setting its lights before this one, as a mod passing a light on does.
     */
    void putIn(String setGroup, String name, Light light) {
        LightHandle handle = live(name);
        if (handle != null) {
            handle.remove();
            placed.remove(name);
        }
        for (String other : SET_GROUPS) {
            if (!other.equals(setGroup) && setLights.get(other).remove(name) != null) {
                give(other);
            }
        }
        setLights.get(setGroup).put(name, light);
        give(setGroup);
    }

    /**
     * Has the two groups given their lights at once give them that way, each cleared first, so that lights given one
     * way never linger beside those given another.
     */
    void way(Way given) {
        way = given;
        setLights.values().forEach(Map::clear);
        setGroups().forEach(AbstractLightGroup::clear);
    }

    /** The groups given their lights at once, of both kinds. */
    private List<AbstractLightGroup> setGroups() {
        List<AbstractLightGroup> all = new ArrayList<>(keyedSets.values());
        all.addAll(listSets.values());
        return all;
    }

    /** The light placed by that name, or null when there is none: leaving a level takes every light away. */
    Light get(String name) {
        LightHandle handle = live(name);
        if (handle != null) {
            return handle.light().orElse(null);
        }
        String setGroup = setGroupOf(name);
        return setGroup == null ? null : setLights.get(setGroup).get(name);
    }

    /** That one of the two groups given their lights at once holding the light of that name, or null for neither. */
    String setGroupOf(String name) {
        return SET_GROUPS.stream().filter(setGroup -> setLights.get(setGroup).containsKey(name)).findFirst()
            .orElse(null);
    }

    /** Takes the light placed by that name away, fading out where it was drawn; whether there was one. */
    boolean remove(String name) {
        LightHandle handle = live(name);
        if (handle != null) {
            handle.remove();
            placed.remove(name);
            return true;
        }
        return leaveSetGroups(name);
    }

    /** Takes every light placed away; how many were still there. */
    int clear() {
        int count = lights().size();
        if (group != null) {
            group.clear();
        }
        placed.clear();
        setLights.values().forEach(Map::clear);
        setGroups().forEach(AbstractLightGroup::clear);
        return count;
    }

    /** Clears that one of the two groups given their lights at once, as a mod switching them off does; how many. */
    int clear(String setGroup) {
        int count = setLights.get(setGroup).size();
        setLights.get(setGroup).clear();
        keyedSets.get(setGroup).clear();
        listSets.get(setGroup).clear();
        return count;
    }

    /** Eases the color and intensity of the lights between ticks, as groups do unless told not to, or not. */
    void smooth(boolean on) {
        group().smooth(on);
        setGroups().forEach(setGroup -> setGroup.smooth(on));
    }

    /** Has the lights move with the pose given, read as its own coordinates, or stay in the world's for null. */
    void follow(PoseSource pose) {
        group().follow(pose);
        setGroups().forEach(setGroup -> setGroup.follow(pose));
    }

    /** The lights still placed, by name, those placed one by one first, in the order first placed, then the groups'. */
    Map<String, Light> lights() {
        placed.values().removeIf(LightHandle::removed);
        Map<String, Light> lights = new LinkedHashMap<>();
        placed.forEach((name, handle) -> handle.light().ifPresent(light -> lights.put(name, light)));
        setLights.values().forEach(lights::putAll);
        return lights;
    }

    /** The handle of the light placed by that name one by one, or null when there is none. */
    LightHandle handle(String name) {
        return live(name);
    }

    /** Takes the light of that name out of the group given its lights at once that holds it; whether one did. */
    private boolean leaveSetGroups(String name) {
        String setGroup = setGroupOf(name);
        if (setGroup == null) {
            return false;
        }
        setLights.get(setGroup).remove(name);
        give(setGroup);
        return true;
    }

    /** Gives that group its lights, by key, in the order of their names or by place. */
    private void give(String setGroup) {
        TreeMap<String, Light> lights = setLights.get(setGroup);
        switch (way) {
            case KEY -> keyedSets.get(setGroup).set(Map.copyOf(lights));
            case ORDER -> listSets.get(setGroup).set(List.copyOf(lights.values()));
            case PLACE -> keyedSets.get(setGroup).set(LightKey.byPlace(List.copyOf(lights.values())));
        }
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

    private HandleLightGroup group() {
        if (group == null) {
            group = LuminelApi.owner(OWNER).newHandleGroup();
        }
        return group;
    }
}

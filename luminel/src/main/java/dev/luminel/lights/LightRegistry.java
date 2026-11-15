package dev.luminel.lights;

import dev.luminel.api.Light;
import dev.luminel.api.LightEngine;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightPriority;
import dev.luminel.api.LightStatus;
import dev.luminel.api.PoseSource;
import dev.luminel.backend.DrawnLight;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Every light placed through the API, behind it as its engine: the owners' groups, each with its lights, priority,
 * pose, lease and shadows, and each light by its handle. Each client tick it runs the leases down; each frame it
 * places the lights by their groups' poses, or aboard the ships whose plots they are given in ({@link Ships}), and
 * chooses those a backend draws ({@link Selection}). Leaving a level takes every light away. A group's settings are
 * kept as long as the mod keeps the group; its lights keep it alive while they are placed, so a lease still runs out
 * on lights whose mod has forgotten them.
 */
public final class LightRegistry implements LightEngine {
    /** The status before Luminel has said what it can draw. */
    private static final LightStatus NOTHING_DRAWN = LightStatus.of("none", false, 0, Set.of(), false);

    /** Each group of the API given a light or a setting, kept while the mod keeps the group. */
    private final Map<LightGroup, Group> groups = new WeakHashMap<>();
    /** The groups with lights placed, in the order they were first lit. */
    private final Set<Group> lit = new LinkedHashSet<>();
    /** Every light placed, by its handle. */
    private final Map<LightHandle, PlacedLight> lights = new HashMap<>();
    private final Selection selection;
    /** What Luminel can do at the moment, read on any thread. */
    private volatile LightStatus status = NOTHING_DRAWN;
    /** Client ticks counted since the registry started, and the time of the last frame in ticks, or -1 before one. */
    private long ticks;
    private double lastFrame = -1;

    /** A registry placing lights given in a ship's plot aboard the ship of {@code ships} that holds them. */
    public LightRegistry(Ships ships) {
        selection = new Selection(ships);
    }

    @Override
    public void add(LightGroup group, LightHandle handle, Light light) {
        Group kept = group(group);
        if (kept.lights.isEmpty()) {
            kept.renew();
            lit.add(kept);
        }
        PlacedLight placed = new PlacedLight(handle, kept, light);
        kept.lights.add(placed);
        lights.put(handle, placed);
    }

    @Override
    public void set(LightHandle handle, Light light) {
        PlacedLight placed = lights.get(handle);
        if (placed != null) {
            placed.set(light);
        }
    }

    @Override
    public void remove(LightHandle handle) {
        PlacedLight placed = lights.remove(handle);
        if (placed == null) {
            return;
        }
        placed.group.lights.remove(placed);
        if (placed.group.lights.isEmpty()) {
            lit.remove(placed.group);
        }
    }

    @Override
    public boolean removed(LightHandle handle) {
        return !lights.containsKey(handle);
    }

    @Override
    public void clear(LightGroup group) {
        Group kept = groups.get(group);
        if (kept != null) {
            clear(kept);
        }
    }

    @Override
    public void clear(LightOwner owner) {
        List.copyOf(lit).stream().filter(group -> group.owner == owner).forEach(this::clear);
    }

    @Override
    public void priority(LightGroup group, LightPriority priority) {
        group(group).priority = priority;
    }

    @Override
    public void follow(LightGroup group, PoseSource pose) {
        group(group).pose = pose;
    }

    @Override
    public void lease(LightGroup group, int ticks) {
        Group kept = group(group);
        kept.leaseTicks = ticks;
        kept.renew();
    }

    @Override
    public void renew(LightGroup group) {
        group(group).renew();
    }

    @Override
    public void shadows(LightGroup group, boolean on) {
        group(group).shadows = on;
    }

    @Override
    public LightStatus status() {
        return status;
    }

    /** Says what Luminel can do now, for the API's status. */
    public void publish(LightStatus now) {
        status = now;
    }

    /** How many lights are placed, drawn or not. */
    public int count() {
        return lights.size();
    }

    /** A client tick: runs every lease down, clearing the groups whose lease runs out. */
    public void tick() {
        ticks++;
        List<Group> runOut = new ArrayList<>();
        for (Group group : lit) {
            if (group.leaseRunsOut()) {
                runOut.add(group);
            }
        }
        runOut.forEach(this::clear);
    }

    /** Takes every light away at once, as the player leaves the level they lit; their handles are removed. */
    public void leaveLevel() {
        List.copyOf(lit).forEach(this::clear);
        selection.forget();
    }

    /**
     * The frame's lights for a backend taking {@code maxLights} of the {@code kinds} given, seen from {@code view}:
     * each placed by its group's pose, chosen, ranked and faded as {@link Selection} says.
     */
    public List<? extends DrawnLight> frame(Viewpoint view, int maxLights, Set<Class<? extends Light>> kinds) {
        double now = ticks + view.partialTick();
        float elapsed = lastFrame < 0 ? 0F : (float) Math.max(now - lastFrame, 0);
        lastFrame = now;
        return selection.choose(lit, view, maxLights, kinds, elapsed);
    }

    /** The registry's record of a group of the API, made as it is first given a light or a setting. */
    private Group group(LightGroup group) {
        return groups.computeIfAbsent(group, made -> new Group(made.owner()));
    }

    /** Takes every light of a group away, their handles removed; they fade out where they were drawn. */
    private void clear(Group group) {
        group.lights.forEach(placed -> lights.remove(placed.handle));
        group.lights.clear();
        lit.remove(group);
    }
}

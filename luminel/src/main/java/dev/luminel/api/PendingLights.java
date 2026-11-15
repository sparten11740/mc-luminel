package dev.luminel.api;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * What the API is called with before Luminel starts, handed to Luminel's engine as it does, so that a mod whose own
 * start-up runs before Luminel's places its lights all the same. It keeps what the calls leave, not the calls: the
 * lights still placed, each with its group, and each group's priority, pose, lease and shadows, so a light set many
 * times is held once and a removed one not at all. Before Luminel starts the client's main thread is not known, so
 * calls may come from any thread, and each holds this object's lock; a call on its way as Luminel starts goes to the
 * engine.
 */
final class PendingLights implements LightEngine {
    /** The status until Luminel starts: nothing drawn. */
    private static final LightStatus NOT_STARTED = LightStatus.of("none", false, 0, Set.of(), false);

    /** The lights placed and not taken away, by handle, in the order they were added. */
    private final Map<LightHandle, Placed> lights = new LinkedHashMap<>();
    /** The settings of each group given any, in the order they were first given. */
    private final Map<LightGroup, Settings> groups = new LinkedHashMap<>();
    /** The engine everything was handed to, once Luminel has started. */
    private LightEngine handedTo;

    /** A light kept, and the group it was added to. */
    private record Placed(LightGroup group, Light light) {
    }

    /** A group's settings as they were last given; a lease of 0 ticks is none. */
    private static final class Settings {
        private LightPriority priority = LightPriority.NORMAL;
        private PoseSource pose;
        private int leaseTicks;
        private boolean shadows = LightGroup.DEFAULT_SHADOWS;
    }

    /** Hands everything kept to the engine Luminel started, groups' settings first, then the lights in order. */
    synchronized void handOver(LightEngine engine) {
        groups.forEach((group, settings) -> handOverSettings(engine, group, settings));
        lights.forEach((handle, placed) -> engine.add(placed.group(), handle, placed.light()));
        lights.clear();
        groups.clear();
        handedTo = engine;
    }

    private static void handOverSettings(LightEngine engine, LightGroup group, Settings settings) {
        engine.priority(group, settings.priority);
        engine.follow(group, settings.pose);
        engine.shadows(group, settings.shadows);
        if (settings.leaseTicks > 0) {
            engine.lease(group, settings.leaseTicks);
        }
    }

    @Override
    public synchronized void add(LightGroup group, LightHandle handle, Light light) {
        if (!forwarded(engine -> engine.add(group, handle, light))) {
            lights.put(handle, new Placed(group, light));
        }
    }

    @Override
    public synchronized void set(LightHandle handle, Light light) {
        if (!forwarded(engine -> engine.set(handle, light))) {
            lights.computeIfPresent(handle, (kept, placed) -> new Placed(placed.group(), light));
        }
    }

    /**
     * Keeps the group's lights as given, matched by position with those kept for it, which keep their places in the
     * order of all the lights kept.
     */
    @Override
    public synchronized void set(LightGroup group, List<? extends Light> given) {
        if (forwarded(engine -> engine.set(group, given))) {
            return;
        }
        List<LightHandle> had = lights.entrySet().stream().filter(kept -> kept.getValue().group() == group)
            .map(Map.Entry::getKey).toList();
        for (int at = 0; at < given.size(); at++) {
            LightHandle handle = at < had.size() ? had.get(at) : new LightHandle();
            lights.put(handle, new Placed(group, given.get(at)));
        }
        had.subList(Math.min(given.size(), had.size()), had.size()).forEach(lights::remove);
    }

    @Override
    public synchronized Light light(LightHandle handle) {
        if (handedTo != null) {
            LuminelApi.checkThread();
            return handedTo.light(handle);
        }
        Placed placed = lights.get(handle);
        return placed == null ? null : placed.light();
    }

    @Override
    public synchronized void remove(LightHandle handle) {
        if (!forwarded(engine -> engine.remove(handle))) {
            lights.remove(handle);
        }
    }

    @Override
    public synchronized boolean removed(LightHandle handle) {
        if (handedTo != null) {
            LuminelApi.checkThread();
            return handedTo.removed(handle);
        }
        return !lights.containsKey(handle);
    }

    @Override
    public synchronized void clear(LightGroup group) {
        if (!forwarded(engine -> engine.clear(group))) {
            lights.values().removeIf(placed -> placed.group() == group);
        }
    }

    @Override
    public synchronized void clear(LightOwner owner) {
        if (!forwarded(engine -> engine.clear(owner))) {
            lights.values().removeIf(placed -> placed.group().owner() == owner);
        }
    }

    @Override
    public synchronized void priority(LightGroup group, LightPriority priority) {
        if (!forwarded(engine -> engine.priority(group, priority))) {
            settings(group).priority = priority;
        }
    }

    @Override
    public synchronized void follow(LightGroup group, PoseSource pose) {
        if (!forwarded(engine -> engine.follow(group, pose))) {
            settings(group).pose = pose;
        }
    }

    @Override
    public synchronized void lease(LightGroup group, int ticks) {
        if (!forwarded(engine -> engine.lease(group, ticks))) {
            settings(group).leaseTicks = ticks;
        }
    }

    @Override
    public synchronized void shadows(LightGroup group, boolean on) {
        if (!forwarded(engine -> engine.shadows(group, on))) {
            settings(group).shadows = on;
        }
    }

    /** No tick passes before Luminel starts, so a lease starts as it is handed over and needs no renewing yet. */
    @Override
    public synchronized void renew(LightGroup group) {
        forwarded(engine -> engine.renew(group));
    }

    @Override
    public LightStatus status() {
        return NOT_STARTED;
    }

    private Settings settings(LightGroup group) {
        return groups.computeIfAbsent(group, kept -> new Settings());
    }

    /**
     * Hands a call to the engine instead, when Luminel started while the call was on its way, once its thread is
     * checked; whether it did.
     */
    private boolean forwarded(Consumer<LightEngine> call) {
        if (handedTo == null) {
            return false;
        }
        LuminelApi.checkThread();
        call.accept(handedTo);
        return true;
    }
}

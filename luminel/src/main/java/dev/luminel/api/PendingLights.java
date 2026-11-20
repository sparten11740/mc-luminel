package dev.luminel.api;

import dev.luminel.api.LightEngine.GroupSettings;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The API's calls made before Luminel starts, handed to its engine as it does. It keeps what the calls leave, not the
 * calls: the lights still placed and each group's latest settings. Calls may come on any thread and hold this object's
 * lock; one on its way as Luminel starts goes to the engine. What it keeps is bounded ({@link #MOST_KEPT}), as on a
 * server Luminel never starts while mods may still call every tick.
 */
final class PendingLights implements LightEngine {
    /**
     * The most lights, groups' settings and drawings after the lights, each, kept before Luminel starts: far more than
     * a mod places before a level opens, and a few hundred kilobytes where Luminel never starts.
     */
    static final int MOST_KEPT = 4096;

    /** The lights placed and not taken away, by handle, in the order they were added. */
    private final Map<LightHandle, Placed> lights = new LinkedHashMap<>();
    /** The settings of each group given any, the last given of each, in the order the groups were first given any. */
    private final Map<LightGroup, GroupSettings> groups = new LinkedHashMap<>();
    /** What mods would have called after the lights, in the order handed over. */
    private final List<Consumer<LitFrame>> afterLights = new ArrayList<>();
    /** The engine everything was handed to, once Luminel has started. */
    private LightEngine handedTo;
    /** Whether a call let go past the bound has been logged, which is done once. */
    private boolean letGoLogged;

    /** A light kept, and the group it was added to. */
    private record Placed(LightGroup group, Light light) {
    }

    /** Hands everything kept to the engine Luminel started, groups' settings first, then the lights in order. */
    synchronized void handOver(LightEngine engine) {
        groups.forEach(engine::settings);
        lights.forEach((handle, placed) -> engine.add(placed.group(), handle, placed.light()));
        afterLights.forEach(engine::afterLights);
        lights.clear();
        groups.clear();
        afterLights.clear();
        handedTo = engine;
    }

    @Override
    public synchronized void add(LightGroup group, LightHandle handle, Light light) {
        if (!forwarded(engine -> engine.add(group, handle, light)) && room(lights.size())) {
            lights.put(handle, new Placed(group, light));
        }
    }

    @Override
    public synchronized void set(LightHandle handle, Light light) {
        if (!forwarded(engine -> engine.set(handle, light))) {
            lights.computeIfPresent(handle, (kept, placed) -> new Placed(placed.group(), light));
        }
    }

    /** Matches the lights by index with those kept for the group; lights added past the bound are let go. */
    @Override
    public synchronized void set(LightGroup group, List<? extends Light> given) {
        if (forwarded(engine -> engine.set(group, given))) {
            return;
        }
        List<LightHandle> had = lights.entrySet().stream().filter(kept -> kept.getValue().group() == group)
            .map(Map.Entry::getKey).toList();
        int keep = Math.min(given.size(), had.size());
        for (int at = 0; at < keep; at++) {
            lights.put(had.get(at), new Placed(group, given.get(at)));
        }
        had.subList(keep, had.size()).forEach(lights::remove);
        for (int at = keep; at < given.size() && room(lights.size()); at++) {
            lights.put(new LightHandle(), new Placed(group, given.get(at)));
        }
    }

    /** A flash before Luminel starts is let go: nothing could draw it, and its moment passes before anything can. */
    @Override
    public synchronized void flash(LightGroup group, Light light, int ticks) {
        forwarded(engine -> engine.flash(group, light, ticks));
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

    /** Nothing is drawn before Luminel starts. */
    @Override
    public synchronized float shown(LightHandle handle) {
        if (handedTo != null) {
            LuminelApi.checkThread();
            return handedTo.shown(handle);
        }
        return 0F;
    }

    /** Nothing is drawn before Luminel starts. */
    @Override
    public synchronized float shown(LightGroup group, int index) {
        if (handedTo != null) {
            LuminelApi.checkThread();
            return handedTo.shown(group, index);
        }
        return 0F;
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
    public synchronized boolean hasLights(LightGroup group) {
        if (handedTo != null) {
            LuminelApi.checkThread();
            return handedTo.hasLights(group);
        }
        return lights.values().stream().anyMatch(placed -> placed.group() == group);
    }

    /** Keeps the settings given over those kept for the group; a group past the bound keeps none. */
    @Override
    public synchronized void settings(LightGroup group, GroupSettings given) {
        if (forwarded(engine -> engine.settings(group, given))) {
            return;
        }
        GroupSettings kept = groups.get(group);
        if (kept != null || room(groups.size())) {
            groups.put(group, kept == null ? given : given.over(kept));
        }
    }

    /** No tick passes before Luminel starts, so a lease starts as it is handed over and needs no renewing yet. */
    @Override
    public synchronized void renew(LightGroup group) {
        forwarded(engine -> engine.renew(group));
    }

    /** Nothing is drawn until Luminel starts. */
    @Override
    public LightStatus status() {
        return LightStatus.none();
    }

    /** No level is open before Luminel starts, on the client's first tick; the engine's once it has. */
    @Override
    public synchronized Object level() {
        return handedTo == null ? null : handedTo.level();
    }

    /** Kept until Luminel starts, within the bound, or handed straight to the engine once it has. */
    @Override
    public synchronized void afterLights(Consumer<LitFrame> drawing) {
        if (handedTo != null) {
            handedTo.afterLights(drawing);
        } else if (room(afterLights.size())) {
            afterLights.add(drawing);
        }
    }

    /** Whether it is kept, or still called by the engine once Luminel has started. */
    @Override
    public synchronized boolean callsAfterLights(Consumer<LitFrame> drawing) {
        return handedTo != null ? handedTo.callsAfterLights(drawing) : afterLights.contains(drawing);
    }

    @Override
    public synchronized void stopAfterLights(Consumer<LitFrame> drawing) {
        if (handedTo != null) {
            handedTo.stopAfterLights(drawing);
        } else {
            afterLights.remove(drawing);
        }
    }

    /**
     * Whether one more can be kept where {@code kept} are already, within the bound; the first time one cannot, the
     * log says why.
     */
    private boolean room(int kept) {
        if (kept < MOST_KEPT) {
            return true;
        }
        if (!letGoLogged) {
            letGoLogged = true;
            LuminelApi.LOG.log(System.Logger.Level.WARNING, "Luminel keeps at most " + MOST_KEPT + " lights, as many"
                + " groups' settings and as many drawings after the lights, handed to its API before it starts, and"
                + " lets go of any more. It starts on a client's first tick and never on a server, so a mod calling the"
                + " API on a server places lights nothing draws.");
        }
        return false;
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

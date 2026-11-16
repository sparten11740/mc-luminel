package dev.luminel.api;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * What the API is called with before Luminel starts, handed to Luminel's engine as it does, so that a mod whose own
 * start-up runs before Luminel's places its lights all the same. It keeps what the calls leave, not the calls: the
 * lights still placed, each with its group, and each group's priority, pose, lease, shadows and smoothing, so a light
 * set many times is held once and a removed one not at all. Before Luminel starts the client's main thread is not
 * known, so calls may come from any thread, and each holds this object's lock; a call on its way as Luminel starts
 * goes to the engine.
 *
 * <p>What it keeps is bounded ({@link #MOST_KEPT}), as Luminel never starts on a server, whose mods may still call
 * the API every tick: past the bound a call is let go, its light not placed, and the log says so once.
 */
final class PendingLights implements LightEngine {
    /**
     * The most lights, and the most groups' settings, kept before Luminel starts: far more than a mod places before a
     * level is even open, and little enough to hold, a few hundred kilobytes, wherever Luminel never starts.
     */
    static final int MOST_KEPT = 4096;
    /** The API's log, through Java's own logging, as the API names nothing but Java, JOML and itself. */
    private static final System.Logger LOG = System.getLogger("luminel");

    /** The lights placed and not taken away, by handle, in the order they were added. */
    private final Map<LightHandle, Placed> lights = new LinkedHashMap<>();
    /** The settings of each group given any, in the order they were first given. */
    private final Map<LightGroup, Settings> groups = new LinkedHashMap<>();
    /** What mods would have called after the lights, in the order handed over. */
    private final List<Consumer<LitFrame>> afterLights = new ArrayList<>();
    /** The engine everything was handed to, once Luminel has started. */
    private LightEngine handedTo;
    /** Whether a call let go past the bound has been logged, which is done once. */
    private boolean letGoLogged;

    /** A light kept, and the group it was added to. */
    private record Placed(LightGroup group, Light light) {
    }

    /**
     * A group's settings as they were last given; a lease of 0 ticks is none, and shadows or smoothing never given are
     * null, left to the engine, which holds the defaults.
     */
    private static final class Settings {
        private LightPriority priority = LightPriority.NORMAL;
        private PoseSource pose;
        private int leaseTicks;
        private Boolean shadows;
        private Boolean smooth;
    }

    /** Hands everything kept to the engine Luminel started, groups' settings first, then the lights in order. */
    synchronized void handOver(LightEngine engine) {
        groups.forEach((group, settings) -> handOverSettings(engine, group, settings));
        lights.forEach((handle, placed) -> engine.add(placed.group(), handle, placed.light()));
        afterLights.forEach(engine::afterLights);
        lights.clear();
        groups.clear();
        afterLights.clear();
        handedTo = engine;
    }

    private static void handOverSettings(LightEngine engine, LightGroup group, Settings settings) {
        engine.priority(group, settings.priority);
        engine.follow(group, settings.pose);
        if (settings.shadows != null) {
            engine.shadows(group, settings.shadows);
        }
        if (settings.smooth != null) {
            engine.smooth(group, settings.smooth);
        }
        if (settings.leaseTicks > 0) {
            engine.lease(group, settings.leaseTicks);
        }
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

    /**
     * Keeps the group's lights as given, matched by position with those kept for it, which keep their places in the
     * order of all the lights kept; positions added past the bound are let go.
     */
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
    public synchronized float shown(LightGroup group, int position) {
        if (handedTo != null) {
            LuminelApi.checkThread();
            return handedTo.shown(group, position);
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

    @Override
    public synchronized void smooth(LightGroup group, boolean on) {
        if (!forwarded(engine -> engine.smooth(group, on))) {
            settings(group).smooth = on;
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

    /** The settings kept for a group, or, past the bound, settings for it that are let go. */
    private Settings settings(LightGroup group) {
        Settings settings = groups.get(group);
        if (settings == null) {
            settings = new Settings();
            if (room(groups.size())) {
                groups.put(group, settings);
            }
        }
        return settings;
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
            LOG.log(System.Logger.Level.WARNING, "Luminel keeps at most " + MOST_KEPT + " lights, and as many groups'"
                + " settings, placed through its API before it starts, and lets go of any more. It starts on a client's"
                + " first tick and never on a server, so a mod calling the API on a server places lights nothing"
                + " draws.");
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

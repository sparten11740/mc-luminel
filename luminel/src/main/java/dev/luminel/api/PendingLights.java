package dev.luminel.api;

import dev.luminel.api.engine.GroupSettings;
import dev.luminel.api.engine.LightEngine;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The API's calls made before Luminel starts, handed to its engine as it does. It keeps what the calls leave, not the
 * calls: the lights still placed by handle, those each group was last given as a list or by key, each group's latest
 * settings and whether each owner marks full-bright. Calls may come on any thread and hold this object's lock; one on
 * its way as Luminel starts goes to the engine. What it keeps is bounded ({@link #MOST_KEPT}), as on a server Luminel
 * never starts while mods may still call every tick.
 */
final class PendingLights implements LightEngine {
    /**
     * The most lights, groups' settings and drawings after the lights, each, kept before Luminel starts: far more than
     * a mod places before a level opens, and a few hundred kilobytes where Luminel never starts.
     */
    static final int MOST_KEPT = 4096;

    /** The lights placed and not taken away, by handle, in the order they were added. */
    private final Map<LightHandle, Placed> lights = new LinkedHashMap<>();
    /**
     * The lights each group was last given as a list and by key, in the order the groups were first given any, and
     * their counts.
     */
    private final Map<LightGroup, List<? extends Light>> listed = new LinkedHashMap<>();
    private int listedCount;
    private final Map<KeyedLightGroup<?>, Map<?, ? extends Light>> keyed = new LinkedHashMap<>();
    private int keyedCount;
    /** The settings of each group given any, the last given of each, in the order the groups were first given any. */
    private final Map<AbstractLightGroup, GroupSettings> groups = new LinkedHashMap<>();
    /** Whether each owner said its mod marks full-bright, the last said; one a mod, so bounded by the mods. */
    private final Map<LightOwner, Boolean> marking = new LinkedHashMap<>();
    /** What mods would have called after the lights, in the order handed over. */
    private final List<Consumer<LitFrame>> afterLights = new ArrayList<>();
    /** The engine everything was handed to, once Luminel has started. */
    private LightEngine handedTo;
    /** Whether a call let go past the bound has been logged, which is done once. */
    private boolean letGoLogged;

    /** A light kept, and the group it was added to. */
    private record Placed(HandleLightGroup group, Light light) {
    }

    /**
     * Hands everything kept to the engine Luminel started, owners' marks and groups' settings first, then the lights by
     * handle in order, then those given as a list, then by key.
     */
    synchronized void handOver(LightEngine engine) {
        marking.forEach(engine::marksFullBright);
        groups.forEach(engine::settings);
        lights.forEach((handle, placed) -> engine.add(placed.group(), handle, placed.light()));
        listed.forEach(engine::set);
        keyed.forEach(engine::set);
        afterLights.forEach(engine::afterLights);
        lights.clear();
        listed.clear();
        listedCount = 0;
        keyed.clear();
        keyedCount = 0;
        groups.clear();
        marking.clear();
        afterLights.clear();
        handedTo = engine;
    }

    @Override
    public synchronized void add(HandleLightGroup group, LightHandle handle, Light light) {
        if (forwarded(engine -> engine.add(group, handle, light))) {
            return;
        }
        if (room(lightsKept())) {
            lights.put(handle, new Placed(group, light));
        }
    }

    @Override
    public synchronized void set(LightHandle handle, Light light) {
        if (!forwarded(engine -> engine.set(handle, light))) {
            lights.computeIfPresent(handle, (kept, placed) -> new Placed(placed.group(), light));
        }
    }

    /** Keeps the lights given in place of those kept for the group; past the bound only as many as fit. */
    @Override
    public synchronized void set(LightGroup group, List<? extends Light> given) {
        if (forwarded(engine -> engine.set(group, given))) {
            return;
        }
        dropListed(group);
        List<? extends Light> kept = given;
        int room = MOST_KEPT - lightsKept();
        if (given.size() > room) {
            logLetGoOnce();
            kept = List.copyOf(given.subList(0, room));
        }
        if (!kept.isEmpty()) {
            listed.put(group, kept);
            listedCount += kept.size();
        }
    }

    /** Keeps the lights given by key in place of those kept for the group; past the bound only as many as fit. */
    @Override
    public synchronized void set(KeyedLightGroup<?> group, Map<?, ? extends Light> given) {
        if (forwarded(engine -> engine.set(group, given))) {
            return;
        }
        dropKeyed(group);
        Map<?, ? extends Light> kept = given;
        int room = MOST_KEPT - lightsKept();
        if (given.size() > room) {
            logLetGoOnce();
            kept = first(given, room);
        }
        if (!kept.isEmpty()) {
            keyed.put(group, kept);
            keyedCount += kept.size();
        }
    }

    /** The first {@code count} lights of a map given by key, in its order. */
    private static Map<?, ? extends Light> first(Map<?, ? extends Light> given, int count) {
        Map<Object, Light> first = new LinkedHashMap<>();
        for (Map.Entry<?, ? extends Light> entry : given.entrySet()) {
            if (first.size() == count) {
                break;
            }
            first.put(entry.getKey(), entry.getValue());
        }
        return Map.copyOf(first);
    }

    /** Lets go of the lights kept for the group as a list. */
    private void dropListed(AbstractLightGroup group) {
        List<? extends Light> dropped = listed.remove(group);
        listedCount -= dropped == null ? 0 : dropped.size();
    }

    /** Lets go of the lights kept for the group by key. */
    private void dropKeyed(AbstractLightGroup group) {
        Map<?, ? extends Light> dropped = keyed.remove(group);
        keyedCount -= dropped == null ? 0 : dropped.size();
    }

    /** The lights kept, by handle, as a list or by key. */
    private int lightsKept() {
        return lights.size() + listedCount + keyedCount;
    }

    /** A flash before Luminel starts is let go: nothing could draw it, and its moment passes before anything can. */
    @Override
    public synchronized void flash(AbstractLightGroup group, Light light, int ticks) {
        forwarded(engine -> engine.flash(group, light, ticks));
    }

    @Override
    public synchronized Light light(LightHandle handle) {
        Placed placed = lights.get(handle);
        return asked(engine -> engine.light(handle), placed == null ? null : placed.light());
    }

    /** Nothing is drawn before Luminel starts. */
    @Override
    public synchronized float visibility(LightHandle handle) {
        return asked(engine -> engine.visibility(handle), 0F);
    }

    /** No light is placed before Luminel starts. */
    @Override
    public synchronized LightState state(LightHandle handle) {
        return asked(engine -> engine.state(handle), LightState.NONE);
    }

    /** No light is placed before Luminel starts, so none is in sight. */
    @Override
    public synchronized boolean inSight(LightHandle handle) {
        return asked(engine -> engine.inSight(handle), false);
    }

    /** Nothing is drawn before Luminel starts. */
    @Override
    public synchronized float visibility(LightGroup group, int index) {
        return asked(engine -> engine.visibility(group, index), 0F);
    }

    /** No light is placed before Luminel starts. */
    @Override
    public synchronized LightState state(LightGroup group, int index) {
        return asked(engine -> engine.state(group, index), LightState.NONE);
    }

    /** No light is placed before Luminel starts, so none is in sight. */
    @Override
    public synchronized boolean inSight(LightGroup group, int index) {
        return asked(engine -> engine.inSight(group, index), false);
    }

    /** Nothing is drawn before Luminel starts. */
    @Override
    public synchronized float visibility(KeyedLightGroup<?> group, Object key) {
        return asked(engine -> engine.visibility(group, key), 0F);
    }

    /** Nothing is continued before Luminel starts, as no light has been taken away to continue. */
    @Override
    public synchronized boolean continued(KeyedLightGroup<?> group, Object key) {
        return asked(engine -> engine.continued(group, key), false);
    }

    /** No light is placed before Luminel starts. */
    @Override
    public synchronized LightState state(KeyedLightGroup<?> group, Object key) {
        return asked(engine -> engine.state(group, key), LightState.NONE);
    }

    /** No light is placed before Luminel starts, so none is in sight. */
    @Override
    public synchronized boolean inSight(KeyedLightGroup<?> group, Object key) {
        return asked(engine -> engine.inSight(group, key), false);
    }

    @Override
    public synchronized void remove(LightHandle handle) {
        if (!forwarded(engine -> engine.remove(handle))) {
            lights.remove(handle);
        }
    }

    @Override
    public synchronized boolean removed(LightHandle handle) {
        return asked(engine -> engine.removed(handle), !lights.containsKey(handle));
    }

    @Override
    public synchronized void clear(AbstractLightGroup group) {
        if (!forwarded(engine -> engine.clear(group))) {
            lights.values().removeIf(placed -> placed.group() == group);
            dropListed(group);
            dropKeyed(group);
        }
    }

    @Override
    public synchronized void clear(LightOwner owner) {
        if (!forwarded(engine -> engine.clear(owner))) {
            lights.values().removeIf(placed -> placed.group().owner() == owner);
            List.copyOf(listed.keySet()).stream().filter(group -> group.owner() == owner).forEach(this::dropListed);
            List.copyOf(keyed.keySet()).stream().filter(group -> group.owner() == owner).forEach(this::dropKeyed);
        }
    }

    /** Keeps the settings given over those kept for the group; a group past the bound keeps none. */
    @Override
    public synchronized void settings(AbstractLightGroup group, GroupSettings given) {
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
    public synchronized void renew(AbstractLightGroup group) {
        forwarded(engine -> engine.renew(group));
    }

    /** Nothing is drawn until Luminel starts. */
    @Override
    public LightStatus status() {
        return LightStatus.NONE;
    }

    /** Kept until Luminel starts, or handed straight to the engine once it has, from any thread. */
    @Override
    public synchronized void marksFullBright(LightOwner owner, boolean marks) {
        if (handedTo != null) {
            handedTo.marksFullBright(owner, marks);
        } else {
            marking.put(owner, marks);
        }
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
        logLetGoOnce();
        return false;
    }

    /** Tells the log, the first time only, why calls past the bound are let go. */
    private void logLetGoOnce() {
        if (!letGoLogged) {
            letGoLogged = true;
            LuminelApi.LOG.log(System.Logger.Level.WARNING, "Luminel keeps at most " + MOST_KEPT + " lights, as many"
                + " groups' settings and as many drawings after the lights, handed to its API before it starts, and"
                + " lets go of any more. It starts on a client's first tick and never on a server, so a mod calling the"
                + " API on a server places lights nothing draws.");
        }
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

    /**
     * What the engine answers instead, when Luminel started while the question was on its way, once its thread is
     * checked; {@code before} otherwise.
     */
    private <T> T asked(Function<LightEngine, T> ask, T before) {
        if (handedTo == null) {
            return before;
        }
        LuminelApi.checkThread();
        return ask.apply(handedTo);
    }
}

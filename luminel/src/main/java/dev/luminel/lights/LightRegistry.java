package dev.luminel.lights;

import dev.luminel.Luminel;
import dev.luminel.api.AbstractLightGroup;
import dev.luminel.api.BlockBox;
import dev.luminel.api.HandleLightGroup;
import dev.luminel.api.KeyedLightGroup;
import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightKey;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightState;
import dev.luminel.api.LightStatus;
import dev.luminel.api.LitFrame;
import dev.luminel.api.engine.EngineSide;
import dev.luminel.api.engine.GroupSettings;
import dev.luminel.api.engine.LightEngine;
import dev.luminel.api.engine.StatusBuilder;
import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The engine behind the API: every owner's groups and their lights, each light placed by its handle, its index or its
 * key. Each tick it runs the leases down; each frame it expires flashes, places lights by their groups' poses or aboard
 * ships ({@link Ships}), chooses those drawn ({@link Selection}) and lets go of the lights taken away by key that no
 * longer wait under their keys. Leaving a level takes away every light given in it.
 *
 * <p>Poses are other mods' code and may change the lights while the frame's lights are chosen; such changes wait and
 * are made in order after the backend has drawn, so each frame sees one consistent set of lights.
 */
public final class LightRegistry implements LightEngine {
    /**
     * The most of one owner's lights a frame looks at, sixteen times the 256 a backend draws at most; beyond it the
     * farthest are set aside ({@link InPlay}), kept but not drawn until the camera nears them.
     */
    public static final int MOST_LIGHTS_PER_OWNER = 4096;
    /**
     * The most lights one owner may keep placed; a mod reaching it has most likely lost track of its lights, so further
     * lights are refused, their handles removed, and the log says so once.
     */
    public static final int MOST_KEPT_PER_OWNER = 16 * MOST_LIGHTS_PER_OWNER;
    /** A second of sets by place in a row keeping none of a group's keys, its lights then taken to move each tick. */
    static final int MOVING_SETS = 20;

    /**
     * Each group given a light or a setting, kept while the mod keeps the group; {@link #lit} keeps a lit group's
     * record, so a lease still runs out on lights a mod has forgotten.
     */
    private final Map<AbstractLightGroup, Group> groups = new WeakHashMap<>();
    /** The API's groups the mods let go, each noted with its record ({@link Group.ApiGroup}). */
    private final ReferenceQueue<AbstractLightGroup> letGo = new ReferenceQueue<>();
    /** The groups with lights placed, in the order they were first lit, and those with flashes. */
    private final Set<Group> lit = new LinkedHashSet<>();
    private final Set<Group> flashing = new LinkedHashSet<>();
    /** Active leases include empty groups whose owners still keep them for keys. */
    private final Set<Group> leased = new LinkedHashSet<>();
    /** The lights placed with a handle, by it; those a group's {@code set} placed have none. */
    private final Map<LightHandle, PlacedLight> byHandle = new HashMap<>();
    /** Each owner's lights placed, and what is counted and chosen of them. */
    private final Map<LightOwner, Tally> tallies = new HashMap<>();
    private final Selection selection;
    /** The lights each frame looks at, all but those of an owner past its cap set aside. */
    private final InPlay inPlay = new InPlay();
    /** {@link #forget}, made once, for the lights taken away a group at a time. */
    private final Consumer<PlacedLight> forgetting = this::forget;
    private final Ships ships;
    /** How far the frame being drawn falls between two ticks, by the game's timer, for a mod asking what is shown. */
    private final DoubleSupplier partialTick;
    /** The level the client is in now, or null, which groups made for a level are compared with. */
    private final Supplier<?> level;
    /** Lights on their way to a new color or intensity, so a tick keyframes only these. */
    private final List<PlacedLight> easing = new ArrayList<>();
    /** The blocks the placed lights stand in for, and the lights left standing in for nothing until they rest. */
    private final StandInPlaces standIns = new StandInPlaces();
    private final Set<PlacedLight> restless = new LinkedHashSet<>();
    /**
     * Lights taken away while drawn that keep standing in for their blocks until their fade ends, so the blocks' game
     * light returns as the color fades rather than at once.
     */
    private final Set<PlacedLight> fadingOut = new LinkedHashSet<>();
    /** Lights taken away by key, waiting under their keys until taken, faded out or the level left; some no longer. */
    private final List<PlacedLight> waiting = new ArrayList<>();
    /** What Luminel can do at the moment, read on any thread. */
    private volatile LightStatus status = new StatusBuilder().build();
    /** The owners whose mods mark pixels full-bright, written on any thread. */
    private final Set<LightOwner> markingFullBright = ConcurrentHashMap.newKeySet();
    /** What choosing each frame's lights costs of late. */
    private final RecentCost choiceCost = new RecentCost();
    /** What mods draw once a frame's light is on the picture. */
    private final AfterLights afterLights = new AfterLights();
    /** Whether the frame's lights are being chosen; a change asked for meanwhile waits in {@link #afterChoice}. */
    private boolean choosing;
    /** The changes asked for while the frame's lights were chosen, in the order asked, made once they are. */
    private final List<Runnable> afterChoice = new ArrayList<>();
    /** Client ticks counted since the registry started, and the time of the last frame in ticks, or -1 before one. */
    private long ticks;
    /** Frames chosen since the registry started, by which a light placed since the last is known ({@link #fared}). */
    private long frames;
    private double lastFrame = -1;
    /** Where the last frame was seen from, null before one, and the backend's cap and kinds then, for the reports. */
    private Viewpoint lastView;
    private int lastMaxLights;
    private Set<Class<? extends Light>> lastKinds = Set.of();

    /**
     * A registry placing lights given in a ship's plot aboard that ship, reading the frame's partial tick and the level
     * the client is in.
     */
    public LightRegistry(Ships ships, DoubleSupplier partialTick, Supplier<?> level) {
        selection = new Selection(ships, this::easeOn);
        this.ships = ships;
        this.partialTick = partialTick;
        this.level = level;
    }

    /**
     * An owner's lights placed, in no order, with counts for the reports, and its last choice of lights in play
     * ({@link InPlay}): whether it set any aside, the square distance of the farthest it kept, and the tick, light
     * count and camera place it was made at.
     */
    static final class Tally {
        final List<PlacedLight> placed = new ArrayList<>();
        /** The lights its groups sharing keys took away by key, waiting under their keys. */
        final Map<Object, PlacedLight> waiting = new HashMap<>();
        /** The light any of its groups took away last under each key, while it waits, sharing keys or not. */
        final Map<Object, PlacedLight> letGo = new HashMap<>();
        boolean capLogged;
        boolean boxLogged;
        boolean litLetGoLogged;
        boolean unsharedLogged;
        boolean unlikeLogged;
        boolean posedStandInLogged;
        boolean flashStandInLogged;
        boolean keyHashLogged;
        int refused;
        int leasedOut;
        int groups;
        boolean someSetAside;
        double farthestSquared = Double.POSITIVE_INFINITY;
        long chosenAt = Long.MIN_VALUE / 2;
        int lightsChosenFrom;
        double chosenX;
        double chosenY;
        double chosenZ;
    }

    /** Places a light by its handle; the group's lease starts over. */
    @Override
    public void add(HandleLightGroup group, LightHandle handle, Light light) {
        if (choosing) {
            afterChoice.add(() -> add(group, handle, light));
            return;
        }
        Group kept = group(group);
        kept.renew();
        PlacedLight placed = place(kept, handle, light, 0);
        if (placed != null) {
            byHandle.put(handle, placed);
        }
    }

    /** Gives the handle's light a new value; its group's lease starts over. */
    @Override
    public void set(LightHandle handle, Light light) {
        if (choosing) {
            afterChoice.add(() -> set(handle, light));
            return;
        }
        PlacedLight placed = byHandle.get(handle);
        if (placed != null && placed.givenIn == level.get()) {
            placed.group.renew();
            set(placed, light);
        }
    }

    /**
     * Gives the group's lights the lights given, in order, each keeping its place and fade; places any extra, as the
     * owner's cap allows, and takes away those beyond. The group's lease starts over.
     */
    @Override
    public void set(LightGroup group, List<? extends Light> given) {
        if (choosing) {
            afterChoice.add(() -> set(group, given));
            return;
        }
        Group kept = group(group);
        kept.renew();
        int keep = Math.min(kept.lights.size(), given.size());
        for (int at = 0; at < keep; at++) {
            set(kept.lights.get(at), given.get(at));
        }
        for (int at = keep; at < given.size(); at++) {
            place(kept, null, given.get(at), 0);
        }
        while (kept.lights.size() > given.size()) {
            PlacedLight beyond = kept.lights.remove(kept.lights.size() - 1);
            standForNothing(beyond);
            forget(beyond);
        }
        if (kept.empty()) {
            darken(kept);
        }
    }

    /**
     * Gives the group's lights by key the lights given, each keeping its place and fade, a key new to the group taking
     * the light waiting under it where it may and otherwise placing one, once those by keys no longer given are taken
     * away. Steady, one look-up and a stamp a key; the group's lights are walked only where fewer keys are found than
     * it holds. The group's lease starts over.
     */
    @Override
    public void set(KeyedLightGroup<?> group, Map<?, ? extends Light> given) {
        if (choosing) {
            afterChoice.add(() -> set(group, given));
            return;
        }
        Group kept = group(group);
        kept.renew();
        int set = ++kept.keyedSets;
        int held = kept.byKey.size();
        int found = 0;
        for (Map.Entry<?, ? extends Light> entry : given.entrySet()) {
            PlacedLight placed = kept.byKey.get(entry.getKey());
            if (placed != null) {
                set(placed, entry.getValue());
                placed.keyedSet = set;
                found++;
            }
        }
        if (found < held) {
            letGoOfUnset(kept, set);
        }
        if (given.size() > found) {
            given.forEach((key, light) -> placeIfNew(kept, key, light, set));
        }
        noteMoving(kept, found == 0 && held > 0 && !given.isEmpty(), given);
        if (kept.empty()) {
            darken(kept);
        }
    }

    /**
     * Counts a group's sets by key in a row that kept none of its keys and gave others; a second of them by place is
     * logged once for the group, as a light kept by where it lies that moves is a new light each time.
     */
    private static void noteMoving(Group group, boolean replaced, Map<?, ? extends Light> given) {
        group.movedSets = replaced ? group.movedSets + 1 : 0;
        if (group.movedSets < MOVING_SETS || group.movingLogged
            || given.keySet().stream().noneMatch(LightKey.class::isInstance)) {
            return;
        }
        group.movingLogged = true;
        Luminel.LOGGER.warn("{} keeps the lights of its group {} by where they lie (LightKey), and every one has moved"
            + " each set for a second: a light kept by place that moves is a new light each time, fading out as"
            + " another fades in. Key a moving light by something of its own, or give it a handle; this is said once"
            + " for the group.", group.owner.modId(), group.number);
    }

    /** Takes away the group's lights that its set by key {@code set} did not give, each waiting under its key. */
    private void letGoOfUnset(Group group, int set) {
        int kept = 0;
        for (int at = 0; at < group.lights.size(); at++) {
            PlacedLight placed = group.lights.get(at);
            if (placed.keyedSet == set) {
                group.lights.set(kept++, placed);
            } else {
                unkey(group, placed);
                forget(placed);
                waitUnderKey(placed);
            }
        }
        group.lights.subList(kept, group.lights.size()).clear();
    }

    /**
     * Takes a light out of its group's lights by key; one whose key's hash changed since it was set, which the map no
     * longer finds it by, is looked for among them all and logged once for the owner.
     */
    private void unkey(Group group, PlacedLight placed) {
        if (placed.key.hashCode() == placed.keyHash) {
            group.byKey.remove(placed.key);
            return;
        }
        group.byKey.values().remove(placed);
        Tally tally = tally(group.owner);
        if (!tally.keyHashLogged) {
            tally.keyHashLogged = true;
            Luminel.LOGGER.warn("{} changed a key of its group {} after setting it, so its hash changed: {}. A"
                + " changed key may not continue its light. Give keys that never change,"
                + " such as a block's packed position or a record; this is said once for the mod.",
                group.owner.modId(), group.number, placed.key);
        }
    }

    /**
     * Gives the group a light by a key it holds none for, from those waiting under the key where it may take one, else
     * placed anew, unless the owner keeps its most already; both stamped as given by the set {@code set}.
     */
    private void placeIfNew(Group group, Object key, Light light, int set) {
        if (group.byKey.containsKey(key)) {
            return;
        }
        PlacedLight placed = taken(group, key, light, set);
        if (placed == null) {
            noteUnshared(group, key, light);
            placed = place(group, null, light, 0);
        }
        if (placed != null) {
            placed.key = key;
            placed.keyHash = key.hashCode();
            placed.keyedSet = set;
            group.byKey.put(key, placed);
        }
    }

    /**
     * Logs once for the owner a key one of its groups let go by a set, still waiting, set in another where the two
     * don't both share keys, so the light is lit anew; only where the new light shares a block with it, as elsewhere
     * it's another, and not for a cleared group's light, whose object is gone.
     */
    private void noteUnshared(Group group, Object key, Light light) {
        Tally tally = tally(group.owner);
        PlacedLight other = tally.unsharedLogged ? null : tally.letGo.get(key);
        if (other == null || other.waitingIn == null || other.clearedAway || other.group == group
            || group.sharesKeys && other.group.sharesKeys || !other.sharesABlock(group, light)) {
            return;
        }
        tally.unsharedLogged = true;
        Luminel.LOGGER.warn("{} reused key {} in group {} for a light in the same block as one dropped by group {}."
            + " The groups do not share this key, so the new light fades in separately. If you meant to move one"
            + " light between groups, use shareKeys(true) on both and give each light a key unique across your mod."
            + " Logged once per mod.", group.owner.modId(), key, group.number, other.group.number);
    }

    /**
     * The light waiting under the key in the group's scope (its own, or its owner's while it shares keys), given back
     * to the group with its fade, stand-in blocks and shadow and set to the light given; null where none waits, the
     * one waiting lies in a group unlike this one, or the owner keeps its most already.
     */
    private PlacedLight taken(Group group, Object key, Light light, int set) {
        Tally tally = tally(group.owner);
        Map<Object, PlacedLight> scope = group.sharesKeys ? tally.waiting : group.waiting;
        PlacedLight placed = scope.get(key);
        if (placed == null || tally.placed.size() >= MOST_KEPT_PER_OWNER) {
            return null;
        }
        String unlike = group.unlikeness(placed.group, key);
        if (unlike != null) {
            logUnlikeOnce(tally, group, placed.group, unlike);
            return null;
        }
        scope.remove(key);
        tally.letGo.remove(key, placed);
        placed.waitingIn = null;
        placed.clearedAway = false;
        fadingOut.remove(placed);
        if (group.empty()) {
            lightGroup(group);
        }
        placed.group = group;
        placed.continuedAt = set;
        placed.takenAt = frames;
        group.lights.add(placed);
        inPlay.placed(tally, placed, lastView);
        set(placed, light);
        return placed;
    }

    /**
     * Has a light taken away by key wait under its key, in its group's scope, fading out and standing in for its blocks
     * until it is taken or no longer drawn; one waiting under the key already is let go to fade alone.
     */
    private void waitUnderKey(PlacedLight placed) {
        Tally tally = tally(placed.group.owner);
        Map<Object, PlacedLight> scope = placed.group.sharesKeys ? tally.waiting : placed.group.waiting;
        tally.letGo.put(placed.key, placed);
        PlacedLight before = scope.put(placed.key, placed);
        if (before != null && before != placed) {
            before.waitingIn = null;
            letGoUnlessDrawn(before);
        }
        placed.waitingIn = scope;
        placed.waitedFrom = frames;
        if (!placed.waitListed) {
            placed.waitListed = true;
            waiting.add(placed);
        }
        restless.remove(placed);
        fadingOut.add(placed);
    }

    /** Has a light no longer waiting under its key stand in for nothing at once if it is not drawn. */
    private void letGoUnlessDrawn(PlacedLight placed) {
        if (!placed.drawn) {
            fadingOut.remove(placed);
            placed.standIn(false, ticks, standIns);
        }
    }

    /** Lets go of the lights waiting under their keys that are no longer drawn, or of every one, as a level is left. */
    private void stopWaiting(boolean every) {
        int kept = 0;
        for (int at = 0; at < waiting.size(); at++) {
            PlacedLight placed = waiting.get(at);
            if (placed.waitingIn != null && placed.drawn && !every) {
                waiting.set(kept++, placed);
                continue;
            }
            placed.waitListed = false;
            tallies.get(placed.group.owner).letGo.remove(placed.key, placed);
            if (placed.waitingIn != null) {
                placed.waitingIn.remove(placed.key, placed);
                placed.waitingIn = null;
            }
        }
        waiting.subList(kept, waiting.size()).clear();
    }

    /** Gives a placed light a new value, noting it as easing if its color or intensity is on its way. */
    private void set(PlacedLight placed, Light light) {
        placed.givenIn = level.get();
        if (placed.set(light)) {
            easeOn(placed);
        }
        standIn(placed);
    }

    /** Notes a light as easing, for the ticks to keyframe until its color and intensity are as set. */
    private void easeOn(PlacedLight placed) {
        if (!placed.easing) {
            placed.easing = true;
            easing.add(placed);
        }
    }

    /** Places a flash in the group, among its flashes, timed from the first frame that draws it; the lease renews. */
    @Override
    public void flash(AbstractLightGroup group, Light light, int ticks) {
        if (choosing) {
            afterChoice.add(() -> flash(group, light, ticks));
            return;
        }
        Group kept = group(group);
        kept.renew();
        place(kept, null, light, ticks);
    }

    @Override
    public Light light(LightHandle handle) {
        PlacedLight placed = byHandle.get(handle);
        return placed == null ? null : placed.light();
    }

    @Override
    public void remove(LightHandle handle) {
        if (choosing) {
            afterChoice.add(() -> remove(handle));
            return;
        }
        PlacedLight placed = byHandle.remove(handle);
        if (placed != null) {
            takeAway(placed);
        }
    }

    /** Takes a light of a group away, its handle already let go of, leaving the group unlit if that was its last. */
    private void takeAway(PlacedLight placed) {
        forget(placed);
        placed.group.lights.remove(placed);
        if (placed.key != null) {
            placed.group.byKey.remove(placed.key, placed);
        }
        standForNothing(placed);
        if (placed.group.empty()) {
            darken(placed.group);
        }
    }

    @Override
    public float visibility(LightHandle handle) {
        PlacedLight placed = byHandle.get(handle);
        return placed == null ? 0F : placed.shownThisFrame(fadeStepToNow());
    }

    @Override
    public LightState state(LightHandle handle) {
        PlacedLight placed = byHandle.get(handle);
        return placed == null ? LightState.NONE : fared(placed);
    }

    @Override
    public boolean inSight(LightHandle handle) {
        PlacedLight placed = byHandle.get(handle);
        return placed != null && weighedInSight(placed);
    }

    @Override
    public float visibility(LightGroup group, int index) {
        PlacedLight placed = at(group, index);
        return placed == null ? 0F : placed.shownThisFrame(fadeStepToNow());
    }

    @Override
    public LightState state(LightGroup group, int index) {
        PlacedLight placed = at(group, index);
        return placed == null ? LightState.NONE : fared(placed);
    }

    @Override
    public boolean inSight(LightGroup group, int index) {
        PlacedLight placed = at(group, index);
        return placed != null && weighedInSight(placed);
    }

    /** How a light a group holds fared in the last frame drawn: new since it, or as that frame left it. */
    private LightState fared(PlacedLight placed) {
        return placed.placedAt == frames ? LightState.NEW : Inspection.stateOf(this, placed).state();
    }

    /** Whether the last frame drawn weighed a light a group holds in sight; one new since it, not. */
    private boolean weighedInSight(PlacedLight placed) {
        return placed.placedAt != frames && Inspection.inSight(this, placed);
    }

    /** The group's light at that index, in the order placed, or null where it has none. */
    private PlacedLight at(LightGroup group, int index) {
        Group kept = groups.get(group);
        return kept != null && index >= 0 && index < kept.lights.size() ? kept.lights.get(index) : null;
    }

    /** The group's light for that key, or null where it holds none. */
    private PlacedLight byKey(KeyedLightGroup<?> group, Object key) {
        Group kept = groups.get(group);
        return kept == null ? null : kept.byKey.get(key);
    }

    @Override
    public float visibility(KeyedLightGroup<?> group, Object key) {
        PlacedLight placed = byKey(group, key);
        if (placed == null) {
            PlacedLight waiting = waitingFor(group, key);
            return waiting == null ? 0F : waiting.fadingThisFrame(fadeStepToNow());
        }
        return placed.shownThisFrame(fadeStepToNow());
    }

    @Override
    public LightState state(KeyedLightGroup<?> group, Object key) {
        PlacedLight placed = byKey(group, key);
        if (placed == null) {
            return waitingFor(group, key) == null ? LightState.NONE : LightState.WAITING_UNDER_KEY;
        }
        boolean waited = placed.placedAt != frames && waitedThroughLastFrame(placed);
        return waited ? LightState.WAITING_UNDER_KEY : fared(placed);
    }

    @Override
    public boolean inSight(KeyedLightGroup<?> group, Object key) {
        PlacedLight placed = byKey(group, key);
        return placed != null && !waitedThroughLastFrame(placed) && weighedInSight(placed);
    }

    /** Whether a light taken since the last frame waited under its key through it, let go before it was chosen. */
    private boolean waitedThroughLastFrame(PlacedLight placed) {
        return placed.takenAt == frames && placed.waitedFrom < frames;
    }

    /** The light waiting under the key that the group's next set by key would continue, or null. */
    private PlacedLight waitingFor(KeyedLightGroup<?> group, Object key) {
        Group kept = groups.get(group);
        if (kept == null) {
            return null;
        }
        PlacedLight waiting = (kept.sharesKeys ? tally(kept.owner).waiting : kept.waiting).get(key);
        return waiting != null && kept.alike(waiting.group, key) ? waiting : null;
    }

    /** Whether the group's last set by key took the key's light from those waiting. */
    @Override
    public boolean continued(KeyedLightGroup<?> group, Object key) {
        PlacedLight placed = byKey(group, key);
        return placed != null && placed.continuedAt == placed.group.keyedSets;
    }

    /**
     * The share of a whole fade from the last frame to now, by the game's timer as {@link #frame} will read it, so a
     * light's fade this frame is known to mods drawing fallbacks before the frame's lights are chosen.
     */
    private float fadeStepToNow() {
        return lastFrame < 0 ? 0F : ticksSinceLastFrame(ticks + partialTick.getAsDouble()) / Selection.FADE_TICKS;
    }

    /** The ticks from the last frame to {@code now}, never negative. */
    private float ticksSinceLastFrame(double now) {
        return (float) Math.max(now - lastFrame, 0);
    }

    @Override
    public boolean removed(LightHandle handle) {
        return !byHandle.containsKey(handle);
    }

    @Override
    public void clear(AbstractLightGroup group) {
        if (choosing) {
            afterChoice.add(() -> clear(group));
            return;
        }
        Group kept = groups.get(group);
        if (kept != null) {
            clear(kept);
        }
    }

    @Override
    public void clear(LightOwner owner) {
        if (choosing) {
            afterChoice.add(() -> clear(owner));
            return;
        }
        List.copyOf(lit).stream().filter(group -> group.owner == owner).forEach(this::clear);
    }

    @Override
    public void renew(AbstractLightGroup group) {
        if (choosing) {
            afterChoice.add(() -> renew(group));
            return;
        }
        group(group).renew();
    }

    @Override
    public void settings(AbstractLightGroup group, GroupSettings given) {
        if (choosing) {
            afterChoice.add(() -> settings(group, given));
            return;
        }
        Group kept = group(group);
        kept.take(given);
        if (given.leaseTicks() != null) {
            if (kept.leased()) {
                leased.add(kept);
            } else {
                leased.remove(kept);
            }
        }
        if (given.givesPose()) {
            kept.lights.forEach(this::standIn);
        }
    }

    @Override
    public LightStatus status() {
        return status;
    }

    @Override
    public Object level() {
        return level.get();
    }

    @Override
    public void afterLights(Consumer<LitFrame> drawing) {
        afterLights.add(drawing);
    }

    @Override
    public boolean callsAfterLights(Consumer<LitFrame> drawing) {
        return afterLights.contains(drawing);
    }

    @Override
    public void stopAfterLights(Consumer<LitFrame> drawing) {
        afterLights.remove(drawing);
    }

    /** Whether any mod draws after the lights, so that a frame is made for them only then. */
    public boolean announces() {
        return !afterLights.isEmpty();
    }

    /** Tells the mods that draw after the lights that this frame's light is on the picture. */
    public void announce(LitFrame frame) {
        afterLights.announce(frame);
    }

    /** Says what Luminel can do now, for the API's status. */
    public void publish(LightStatus now) {
        status = now;
    }

    @Override
    public void marksFullBright(LightOwner owner, boolean marks) {
        if (marks) {
            markingFullBright.add(owner);
        } else {
            markingFullBright.remove(owner);
        }
    }

    /** Whether any mod marks pixels full-bright, so the frames honour the mark; any thread may ask. */
    public boolean marksFullBright() {
        return !markingFullBright.isEmpty();
    }

    /** How many mods mark pixels full-bright; any thread may ask. */
    public int ownersMarkingFullBright() {
        return markingFullBright.size();
    }

    /** Whether the owner's mod marks pixels full-bright; any thread may ask. */
    public boolean marksFullBright(LightOwner owner) {
        return markingFullBright.contains(owner);
    }

    /** How many lights are placed, drawn or not. */
    public int count() {
        int count = 0;
        for (Tally tally : tallies.values()) {
            count += tally.placed.size();
        }
        return count;
    }

    /**
     * A client tick: keyframes the easing lights and, where the level runs, runs the leases down, clearing groups whose
     * lease runs out, which the API lets go of if kept for keys; a frozen level ({@code /tick freeze}) stops the
     * tickers that renew them. A group the mod let go with lights and no lease is logged once for it.
     */
    public void tick(boolean levelRuns) {
        ticks++;
        keyframeEasing();
        List<Group> runOut = new ArrayList<>();
        for (Group group : leased) {
            if (levelRuns && group.leaseRunsOut()) {
                runOut.add(group);
            }
        }
        runOut.forEach(group -> tallies.get(group.owner).leasedOut += group.lights.size() + group.flashes.size());
        runOut.forEach(leased::remove);
        runOut.forEach(this::clear);
        runOut.forEach(LightRegistry::tellLeaseRanOut);
        restless.removeIf(placed -> placed.settle(ticks, standIns));
        noteGroupsLetGo();
    }

    /** Tells the API a group's lease ran out, so a group kept for a key lets the key go. */
    private static void tellLeaseRanOut(Group group) {
        AbstractLightGroup api = group.api == null ? null : group.api.get();
        if (api != null) {
            EngineSide.leaseRanOut(api);
        }
    }

    /** Logs once for its owner a group the mod let go with lights and no lease, which stay until the level is left. */
    private void noteGroupsLetGo() {
        for (Reference<? extends AbstractLightGroup> gone = letGo.poll(); gone != null; gone = letGo.poll()) {
            Group record = ((Group.ApiGroup) gone).record;
            if (record.empty()) {
                leased.remove(record);
            }
            Tally tally = tally(record.owner);
            if (record.lights.isEmpty() || record.leased() || tally.litLetGoLogged) {
                continue;
            }
            tally.litLetGoLogged = true;
            Luminel.LOGGER.warn("{} let go of its group {} while it still had lights and no lease, so they stay until"
                + " the level is left. Clear a group before letting go of it, or give it a lease; this is said once for"
                + " the mod.", record.owner.modId(), record.number);
        }
    }

    /** Keyframes the lights easing, keeping those not steady yet, in the order they began. */
    private void keyframeEasing() {
        int kept = 0;
        for (int at = 0; at < easing.size(); at++) {
            PlacedLight light = easing.get(at);
            light.keyframe();
            light.easing = light.eases() && !light.steady();
            if (light.easing) {
                easing.set(kept++, light);
            }
        }
        easing.subList(kept, easing.size()).clear();
    }

    /**
     * Has a light stand in for its blocks if told to, unless it reaches nowhere or its group follows a pose: in a
     * ship's plot for its blocks there ({@link PlacedLight#standInAboard}), else for the world's; a box past the limits
     * is logged once for the owner.
     */
    private void standIn(PlacedLight placed) {
        Light light = placed.light();
        if (light.standsIn() && placed.group.followsPose()) {
            logPosedStandInOnce(placed.group.owner);
        }
        boolean stands = light.standsIn() && Selection.reaches(light) && !placed.group.followsPose();
        boolean aboard = stands && ships.inPlotGrid(placed.middleX(), placed.middleZ());
        BlockBox box = EngineSide.standInBox(light);
        if (stands && box != null && !StandInPlaces.withinLimits(box)) {
            logBoxOnce(placed.group.owner, box);
        }
        placed.standInAboard(aboard);
        boolean settling = placed.standIn(stands && !aboard, ticks, standIns);
        placed.placedStandingIn = settling || placed.standInBlocks().length > 0 || placed.aboardBlocks().length > 0;
        if (settling) {
            restless.add(placed);
        } else {
            restless.remove(placed);
        }
    }

    /** Has a light taken away stand in for nothing: once its fade ends if it is drawn standing in, else at once. */
    private void standForNothing(PlacedLight placed) {
        restless.remove(placed);
        if (placed.drawn && placed.standInBlocks().length > 0) {
            fadingOut.add(placed);
        } else {
            placed.standIn(false, ticks, standIns);
        }
    }

    /** Has the lights in {@link #fadingOut} let go of their blocks once no longer drawn. */
    private void letFadedGo() {
        Iterator<PlacedLight> lights = fadingOut.iterator();
        while (lights.hasNext()) {
            PlacedLight placed = lights.next();
            if (!placed.drawn) {
                restless.remove(placed);
                placed.standIn(false, ticks, standIns);
                lights.remove();
            }
        }
    }

    /** The blocks the placed lights stand in for, each as {@link dev.luminel.lights.BlockCells} packs it. */
    public Collection<Long> standInBlocks() {
        return standIns.blocks();
    }

    /** The stand-in boxes of the placed lights standing in now, whose blocks {@link #standInBlocks()} holds. */
    public Collection<BlockBox> standInBoxes() {
        return standIns.boxes();
    }

    /** How often the set of stand-in blocks or boxes has changed: the same count, the same blocks and boxes. */
    public int standInVersion() {
        return standIns.version();
    }

    /**
     * The blocks each light told to stand in stands in for now, an entry a light, in no order, empty where none; but
     * for those standing in aboard a ship ({@link #standingInAboard}).
     */
    public List<long[]> standInLights() {
        List<long[]> lights = new ArrayList<>();
        for (Group group : lit) {
            group.lights.stream().filter(placed -> placed.light().standsIn() && placed.aboardBlocks().length == 0)
                .forEach(placed -> lights.add(placed.standInBlocks()));
        }
        return lights;
    }

    /** How many lights stand in aboard a ship, for the blocks they lie in in its plot. */
    public int standingInAboard() {
        int aboard = 0;
        for (Group group : lit) {
            aboard += (int) group.lights.stream().filter(placed -> placed.aboardBlocks().length > 0).count();
        }
        return aboard;
    }

    /** The blocks the light of a handle stands in for now; none for a light not told to, or taken away. */
    public long[] standInBlocks(LightHandle handle) {
        PlacedLight placed = byHandle.get(handle);
        return placed == null ? BlockCells.NONE : placed.standInBlocks();
    }

    /** The groups with lights placed, for the reports. */
    Collection<Group> litGroups() {
        return lit;
    }

    /** The registry's record of a group of the API, or null where it was given neither a light nor a setting. */
    Group recordOf(AbstractLightGroup group) {
        return groups.get(group);
    }

    /** The lights holding the backend's places, placed or fading out, for the reports. */
    List<PlacedLight> drawnLights() {
        return selection.drawn();
    }

    /** The lights the last frame ranked, in the order gathered, for the reports. */
    List<PlacedLight> rankedLights() {
        return selection.candidates();
    }

    /** The lights the last frame chose, best first, for the reports. */
    List<PlacedLight> chosenLights() {
        return selection.chosen();
    }

    /** Each owner's tally, for the reports. */
    Map<LightOwner, Tally> tallies() {
        return tallies;
    }

    /** Where the last frame was seen from, or null before one. */
    Viewpoint lastView() {
        return lastView;
    }

    /** The cap of the backend that took the last frame's lights, 0 for none, and the kinds it drew. */
    int lastMaxLights() {
        return lastMaxLights;
    }

    Set<Class<? extends Light>> lastKinds() {
        return lastKinds;
    }

    /**
     * Takes every light given in another level than the client's now away at once, as the player leaves the level they
     * lit; their handles are removed, and none waits under its key. What the next level's tick gave before the leaving
     * was seen stays, as the game swaps its level before that tick and Luminel sees it after.
     */
    public void leaveLevel() {
        Object now = level.get();
        for (Group group : List.copyOf(lit)) {
            if (now == null || noneGivenIn(group, now)) {
                clear(group);
            } else {
                takeAwayGivenElsewhere(group, now);
            }
        }
        selection.forget();
        stopWaiting(true);
        letFadedGo();
        EngineSide.levelLeft(now);
    }

    private static boolean noneGivenIn(Group group, Object level) {
        return group.lights.stream().noneMatch(placed -> placed.givenIn == level)
            && group.flashes.stream().noneMatch(flash -> flash.givenIn == level);
    }

    /** Takes away a group's lights and flashes given in another level than {@code now}. */
    private void takeAwayGivenElsewhere(Group group, Object now) {
        for (PlacedLight placed : List.copyOf(group.lights)) {
            if (placed.givenIn != now) {
                byHandle.remove(placed.handle);
                takeAway(placed);
            }
        }
        for (PlacedLight flash : List.copyOf(group.flashes)) {
            if (flash.givenIn != now) {
                group.flashes.remove(flash);
                forget(flash);
            }
        }
    }

    /**
     * The frame's lights for a backend taking {@code maxLights} of {@code kinds}, seen from {@code view}, chosen as
     * {@link InPlay} and {@link Selection} say. Changes the poses ask for meanwhile are deferred until
     * {@link #noteShown} completes the frame.
     */
    public List<? extends DrawnLight> frame(Viewpoint view, int maxLights, Set<Class<? extends Light>> kinds) {
        long started = System.nanoTime();
        double now = ticks + view.partialTick();
        float elapsed = lastFrame < 0 ? 0F : ticksSinceLastFrame(now);
        double previous = lastFrame;
        lastFrame = now;
        frames++;
        lastView = view;
        lastMaxLights = maxLights;
        lastKinds = kinds;
        expireFlashes(now, previous);
        List<PlacedLight> chosen;
        choosing = true;
        try {
            if (maxLights > 0) {
                inPlay.chooseAgain(tallies, view, ships, ticks, frames);
            }
            chosen = selection.choose(inPlay.groups(), view, maxLights, kinds, elapsed, frames);
        } finally {
            choosing = false;
        }
        stopWaiting(false);
        letFadedGo();
        choiceCost.add(System.nanoTime() - started);
        return chosen;
    }

    /** Notes whether the backend draws the shadows a spot light reaching past others needs ({@code farReach}). */
    public void drawsFar(boolean on) {
        selection.drawsFar = on;
    }

    /** What choosing each frame's lights has cost of late. */
    public RecentCost choiceCost() {
        return choiceCost;
    }

    /** Makes the changes asked for while the frame's lights were chosen, in the order they were asked for. */
    private void makeChangesAfterChoice() {
        if (afterChoice.isEmpty()) {
            return;
        }
        List<Runnable> changes = List.copyOf(afterChoice);
        afterChoice.clear();
        changes.forEach(Runnable::run);
    }

    /**
     * Notes which of the frame's lights the backend showed, for the API's {@code visibility}: a backend may hold one
     * back, as one waiting for its first shadow volume.
     */
    public void noteShown(Predicate<DrawnLight> showed) {
        try {
            selection.noteShown(showed);
        } finally {
            makeChangesAfterChoice();
        }
    }

    /** The registry's record of a group of the API, made as it is first given a light or a setting. */
    private Group group(AbstractLightGroup group) {
        Group kept = groups.get(group);
        if (kept == null) {
            kept = new Group(group.owner(), ++tally(group.owner()).groups);
            kept.api = new Group.ApiGroup(group, kept, letGo);
            groups.put(group, kept);
        }
        return kept;
    }

    private Tally tally(LightOwner owner) {
        return tallies.computeIfAbsent(owner, made -> new Tally());
    }

    /**
     * Places a light in a group, by its handle or, for a group's {@code set} or a flash, by none; a group that had no
     * lights is lit and its lease starts over. Null when the owner already keeps {@link #MOST_KEPT_PER_OWNER}.
     */
    private PlacedLight place(Group group, LightHandle handle, Light light, int flashTicks) {
        Tally tally = tally(group.owner);
        if (tally.placed.size() >= MOST_KEPT_PER_OWNER) {
            tally.refused++;
            logCapOnce(group.owner, tally);
            return null;
        }
        if (group.empty()) {
            lightGroup(group);
        }
        PlacedLight placed = new PlacedLight(handle, group, light, flashTicks);
        placed.placedAt = frames;
        placed.givenIn = level.get();
        inPlay.placed(tally, placed, lastView);
        if (flashTicks > 0) {
            group.flashes.add(placed);
            flashing.add(group);
            if (light.standsIn()) {
                logFlashStandInOnce(group.owner);
            }
        } else {
            group.lights.add(placed);
            standIn(placed);
        }
        return placed;
    }

    /** Lights a group that had no lights: it starts its lease over and holds its pose. */
    private void lightGroup(Group group) {
        group.renew();
        group.holdPose();
        lit.add(group);
        if (group.leased()) {
            leased.add(group);
        }
    }

    /**
     * Takes every light of a group away, their handles removed, those given by key waiting under their keys; they fade
     * out where they were drawn.
     */
    private void clear(Group group) {
        group.lights.forEach(forgetting);
        group.lights.forEach(placed -> byHandle.remove(placed.handle));
        group.lights.forEach(this::letGo);
        group.lights.clear();
        group.byKey.clear();
        group.flashes.forEach(forgetting);
        group.flashes.clear();
        darken(group);
    }

    /** Has a light taken away wait under its key if it has one, else stand in for nothing. */
    private void letGo(PlacedLight placed) {
        if (placed.key != null) {
            placed.clearedAway = true;
            waitUnderKey(placed);
        } else {
            standForNothing(placed);
        }
    }

    /** Leaves a group without lights unlit, letting go of what of it could keep the API's group alive. */
    private void darken(Group group) {
        lit.remove(group);
        flashing.remove(group);
        group.letPoseGo();
    }

    /**
     * Takes away the flashes whose time is up by {@code now}, in ticks, and leaves unlit the groups they emptied; a
     * flash drawn but not yet timed starts its time at {@code previous}, the last frame.
     */
    private void expireFlashes(double now, double previous) {
        Iterator<Group> groups = flashing.iterator();
        while (groups.hasNext()) {
            Group group = groups.next();
            group.expireFlashes(now, previous, forgetting);
            if (group.flashes.isEmpty()) {
                groups.remove();
            }
            if (group.empty()) {
                darken(group);
            }
        }
    }

    /** Forgets a light taken away from its group, no longer its owner's nor in play. */
    private void forget(PlacedLight light) {
        inPlay.forget(tallies.get(light.group.owner), light);
    }

    /** Logs once for its owner a light told to stand in placed in a group following a pose: none stands in yet. */
    private void logPosedStandInOnce(LightOwner owner) {
        Tally tally = tally(owner);
        if (!tally.posedStandInLogged) {
            tally.posedStandInLogged = true;
            Luminel.LOGGER.warn("{} requested standsIn for a light in a group following a pose. It uses ordinary"
                + " lighting today. A later 1.x release may light the surrounding world at the lamp’s block light"
                + " level, as on a ship. Use standsIn(false) to keep ordinary lighting. Logged once per mod.",
                owner.modId());
        }
    }

    /** Logs once for its owner a flash told to stand in, which ignores it. */
    private void logFlashStandInOnce(LightOwner owner) {
        Tally tally = tally(owner);
        if (!tally.flashStandInLogged) {
            tally.flashStandInLogged = true;
            Luminel.LOGGER.warn("{} requested standsIn for a flash. Flashes use ordinary lighting. Logged once per"
                + " mod.", owner.modId());
        }
    }

    /**
     * Logs once for its owner a light waiting under a key that a group couldn't continue, the groups unlike in the way
     * named.
     */
    private static void logUnlikeOnce(Tally tally, Group group, Group other, String unlike) {
        if (!tally.unlikeLogged) {
            tally.unlikeLogged = true;
            Luminel.LOGGER.warn("{} set a key in its group {} whose light its group {} let go, but the light can't"
                + " pass: {}. Groups pass lights only alike in shadows and pose, so it fades out as a new one fades in;"
                + " this is said once for the mod.", group.owner.modId(), group.number, other.number, unlike);
        }
    }

    /** Tells the log, the first time only for the owner, that it gave a stand-in box past the limits. */
    private void logBoxOnce(LightOwner owner, BlockBox box) {
        Tally tally = tally(owner);
        if (!tally.boxLogged) {
            tally.boxLogged = true;
            Luminel.LOGGER.warn("{} gave a light the stand-in box {}, past the most a box holds, {} blocks a side and"
                + " {} in all, so the light stands in for no box; this is said once for the mod.", owner.modId(), box,
                BlockBox.MAX_SIDE, BlockBox.MAX_BLOCKS);
        }
    }

    /** Tells the log, the first time only, that an owner has reached the cap and its lights go unplaced. */
    private static void logCapOnce(LightOwner owner, Tally tally) {
        if (!tally.capLogged) {
            tally.capLogged = true;
            Luminel.LOGGER.warn("{} has {} lights placed, the most one mod may have at once; Luminel places no more of"
                + " its lights until some are taken away. A mod with this many has most likely lost track of lights it"
                + " no longer removes.", owner.modId(), MOST_KEPT_PER_OWNER);
        }
    }
}

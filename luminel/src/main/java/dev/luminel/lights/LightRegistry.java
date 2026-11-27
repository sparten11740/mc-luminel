package dev.luminel.lights;

import dev.luminel.Luminel;
import dev.luminel.api.Light;
import dev.luminel.api.LightEngine;
import dev.luminel.api.LightEngine.GroupSettings;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightStatus;
import dev.luminel.api.LitFrame;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The engine behind the API: every owner's groups and their lights, each light placed by its handle. Each tick it runs
 * the leases down; each frame it expires flashes, places lights by their groups' poses or aboard ships ({@link Ships})
 * and chooses those drawn ({@link Selection}). Leaving a level takes every light away.
 *
 * <p>Poses are other mods' code and may change the lights while the frame's lights are chosen; such changes wait and
 * are made in order once the choice is done, so the choice never loops over lights changing under it.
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

    /**
     * Each group given a light or a setting, kept while the mod keeps the group; {@link #lit} keeps a lit group's
     * record, so a lease still runs out on lights a mod has forgotten.
     */
    private final Map<LightGroup, Group> groups = new WeakHashMap<>();
    /** The groups with lights placed, in the order they were first lit, and those of them with flashes or a lease. */
    private final Set<Group> lit = new LinkedHashSet<>();
    private final Set<Group> flashing = new LinkedHashSet<>();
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
    /** Lights of smooth groups on their way to a new colour or intensity, so a tick keyframes only these. */
    private final List<PlacedLight> easing = new ArrayList<>();
    /** The blocks the placed lights stand in for, and the lights left standing in for nothing until they rest. */
    private final StandInPlaces standIns = new StandInPlaces();
    private final Set<PlacedLight> restless = new LinkedHashSet<>();
    /**
     * Lights taken away while drawn that keep standing in for their blocks until their fade ends, so the blocks' game
     * light returns as the colour fades rather than at once.
     */
    private final Set<PlacedLight> fadingOut = new LinkedHashSet<>();
    /** What Luminel can do at the moment, read on any thread. */
    private volatile LightStatus status = LightStatus.none();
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
        boolean capLogged;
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

    @Override
    public void add(LightGroup group, LightHandle handle, Light light) {
        if (choosing) {
            afterChoice.add(() -> add(group, handle, light));
            return;
        }
        PlacedLight placed = place(group(group), handle, light, 0);
        if (placed != null) {
            byHandle.put(handle, placed);
        }
    }

    @Override
    public void set(LightHandle handle, Light light) {
        if (choosing) {
            afterChoice.add(() -> set(handle, light));
            return;
        }
        PlacedLight placed = byHandle.get(handle);
        if (placed != null) {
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
            byHandle.remove(beyond.handle);
            standForNothing(beyond);
            forget(beyond);
        }
        if (kept.empty()) {
            darken(kept);
        }
    }

    /** Gives a placed light a new value, noting it as easing if its colour or intensity is on its way. */
    private void set(PlacedLight placed, Light light) {
        if (placed.set(light)) {
            easeOn(placed);
        }
        standIn(placed);
    }

    /** Notes a light as easing, for the ticks to keyframe until its colour and intensity are as set. */
    private void easeOn(PlacedLight placed) {
        if (!placed.easing) {
            placed.easing = true;
            easing.add(placed);
        }
    }

    /** Places a flash in the group, among its flashes, timed from the first frame that draws it. */
    @Override
    public void flash(LightGroup group, Light light, int ticks) {
        if (choosing) {
            afterChoice.add(() -> flash(group, light, ticks));
            return;
        }
        place(group(group), null, light, ticks);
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
        if (placed == null) {
            return;
        }
        forget(placed);
        placed.group.lights.remove(placed);
        standForNothing(placed);
        if (placed.group.empty()) {
            darken(placed.group);
        }
    }

    @Override
    public float shown(LightHandle handle) {
        PlacedLight placed = byHandle.get(handle);
        return placed == null ? 0F : placed.shownThisFrame(fadeStepToNow());
    }

    @Override
    public float shown(LightGroup group, int index) {
        Group kept = groups.get(group);
        boolean held = kept != null && index >= 0 && index < kept.lights.size();
        return held ? kept.lights.get(index).shownThisFrame(fadeStepToNow()) : 0F;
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
    public void clear(LightGroup group) {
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
    public boolean hasLights(LightGroup group) {
        Group kept = groups.get(group);
        return kept != null && !kept.lights.isEmpty();
    }

    @Override
    public void renew(LightGroup group) {
        if (choosing) {
            afterChoice.add(() -> renew(group));
            return;
        }
        group(group).renew();
    }

    @Override
    public void settings(LightGroup group, GroupSettings given) {
        if (choosing) {
            afterChoice.add(() -> settings(group, given));
            return;
        }
        Group kept = group(group);
        kept.take(given);
        if (kept.leased() && lit.contains(kept)) {
            leased.add(kept);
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

    /** How many lights are placed, drawn or not. */
    public int count() {
        int count = 0;
        for (Tally tally : tallies.values()) {
            count += tally.placed.size();
        }
        return count;
    }

    /** A client tick: keyframes the easing lights and runs the leases down, clearing groups whose lease runs out. */
    public void tick() {
        ticks++;
        keyframeEasing();
        List<Group> runOut = new ArrayList<>();
        for (Group group : leased) {
            if (group.leaseRunsOut()) {
                runOut.add(group);
            }
        }
        runOut.forEach(group -> tallies.get(group.owner).leasedOut += group.lights.size() + group.flashes.size());
        runOut.forEach(this::clear);
        restless.removeIf(placed -> placed.settle(ticks, standIns));
    }

    /** Keyframes the lights easing, keeping those not steady yet, in the order they began. */
    private void keyframeEasing() {
        int kept = 0;
        for (int at = 0; at < easing.size(); at++) {
            PlacedLight light = easing.get(at);
            light.keyframe();
            light.easing = light.group.smooth && !light.steady();
            if (light.easing) {
                easing.set(kept++, light);
            }
        }
        easing.subList(kept, easing.size()).clear();
    }

    /** Has a light stand in for its blocks if told to, unless its group follows a pose or it lies in a ship's plot. */
    private void standIn(PlacedLight placed) {
        boolean stands = placed.light().standsIn() && !placed.group.followsPose()
            && !ships.inPlotGrid(placed.middleX(), placed.middleZ());
        placed.placedStandingIn = stands;
        if (placed.standIn(stands, ticks, standIns)) {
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
                placed.standIn(false, ticks, standIns);
                lights.remove();
            }
        }
    }

    /** The blocks the placed lights stand in for, each as {@link dev.luminel.lights.BlockCells} packs it. */
    public Collection<Long> standInBlocks() {
        return standIns.blocks();
    }

    /** How often the set of stand-in blocks has changed: the same count, the same blocks. */
    public int standInVersion() {
        return standIns.version();
    }

    /** The blocks each light told to stand in stands in for now, an entry a light, in no order, empty where none. */
    public List<long[]> standInLights() {
        List<long[]> lights = new ArrayList<>();
        for (Group group : lit) {
            group.lights.stream().filter(placed -> placed.light().standsIn())
                .forEach(placed -> lights.add(placed.standInBlocks()));
        }
        return lights;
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
    Group recordOf(LightGroup group) {
        return groups.get(group);
    }

    /** The lights holding the backend's places, placed or fading out, for the reports. */
    List<PlacedLight> drawnLights() {
        return selection.drawn();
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

    /** Takes every light away at once, as the player leaves the level they lit; their handles are removed. */
    public void leaveLevel() {
        List.copyOf(lit).forEach(this::clear);
        selection.forget();
        letFadedGo();
    }

    /**
     * The frame's lights for a backend taking {@code maxLights} of {@code kinds}, seen from {@code view}, chosen as
     * {@link InPlay} and {@link Selection} say. Changes the poses ask for meanwhile are made once the choice is done,
     * so they show from the next frame.
     */
    public List<? extends DrawnLight> frame(Viewpoint view, int maxLights, Set<Class<? extends Light>> kinds) {
        long started = System.nanoTime();
        double now = ticks + view.partialTick();
        float elapsed = lastFrame < 0 ? 0F : ticksSinceLastFrame(now);
        double previous = lastFrame;
        lastFrame = now;
        lastView = view;
        lastMaxLights = maxLights;
        lastKinds = kinds;
        expireFlashes(now, previous);
        List<PlacedLight> chosen;
        choosing = true;
        try {
            if (maxLights > 0) {
                inPlay.chooseAgain(tallies, view, ships, ticks);
            }
            chosen = selection.choose(inPlay.groups(), view, maxLights, kinds, elapsed);
        } finally {
            choosing = false;
        }
        letFadedGo();
        makeChangesAfterChoice();
        choiceCost.add(System.nanoTime() - started);
        return chosen;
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
     * Notes which of the frame's lights the backend showed, for the API's {@code shown}: a backend may hold one back,
     * as one waiting for its first shadow volume.
     */
    public void noteShown(Predicate<DrawnLight> showed) {
        selection.noteShown(showed);
    }

    /** The registry's record of a group of the API, made as it is first given a light or a setting. */
    private Group group(LightGroup group) {
        return groups.computeIfAbsent(group, made -> new Group(made.owner(), ++tally(made.owner()).groups));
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
            group.renew();
            group.holdPose();
            lit.add(group);
            if (group.leased()) {
                leased.add(group);
            }
        }
        PlacedLight placed = new PlacedLight(handle, group, light, flashTicks);
        inPlay.placed(tally, placed, lastView);
        if (flashTicks > 0) {
            group.flashes.add(placed);
            flashing.add(group);
        } else {
            group.lights.add(placed);
            standIn(placed);
        }
        return placed;
    }

    /** Takes every light of a group away, their handles removed; they fade out where they were drawn. */
    private void clear(Group group) {
        group.lights.forEach(forgetting);
        group.flashes.forEach(forgetting);
        group.lights.forEach(placed -> byHandle.remove(placed.handle));
        group.lights.forEach(this::standForNothing);
        group.lights.clear();
        group.flashes.clear();
        darken(group);
    }

    /** Leaves a group without lights unlit, letting go of what of it could keep the API's group alive. */
    private void darken(Group group) {
        lit.remove(group);
        flashing.remove(group);
        leased.remove(group);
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

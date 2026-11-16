package dev.luminel.lights;

import dev.luminel.Luminel;
import dev.luminel.api.Light;
import dev.luminel.api.LightEngine;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightPriority;
import dev.luminel.api.LightStatus;
import dev.luminel.api.LitFrame;
import dev.luminel.api.PoseSource;
import dev.luminel.backend.BlockCells;
import dev.luminel.backend.DrawnLight;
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

/**
 * Every light placed through the API, behind it as its engine: the owners' groups, each with its lights, priority,
 * pose, lease and shadows, and each light added one by one by its handle. Each client tick it runs the leases down;
 * each frame it takes away the flashes whose time is up, places the lights by their groups' poses, or aboard the
 * ships whose plots they are given in ({@link Ships}), and chooses those a backend draws ({@link Selection}). Leaving
 * a level takes every light away. The poses, other mods' code, run while the frame's lights are chosen, and a pose may
 * change the lights (one finding its thing gone clears its group): such a change is kept and made, in the order made,
 * once the choice is done, so that the choice never loops over lights that change under it. A group's settings are
 * kept as long as the mod keeps the group; its lights keep it alive while they are placed, so a lease still runs out
 * on lights whose mod has forgotten them. An owner has at most {@link #MOST_LIGHTS_PER_OWNER} lights placed at once:
 * past that its lights are not placed, their handles removed, and the log says so once.
 */
public final class LightRegistry implements LightEngine {
    /**
     * The most lights one owner may have placed at once: sixteen times the 256 a backend draws at most, more than any
     * mod's lights in view need, and few enough for each frame to rank them all. A mod that reaches it has most likely
     * lost track of lights it no longer removes, and is kept from slowing every frame.
     */
    public static final int MOST_LIGHTS_PER_OWNER = 4096;

    /** Each group of the API given a light or a setting, kept while the mod keeps the group. */
    private final Map<LightGroup, Group> groups = new WeakHashMap<>();
    /** The groups with lights placed, in the order they were first lit. */
    private final Set<Group> lit = new LinkedHashSet<>();
    /** The lights placed with a handle, by it; those a group's {@code set} placed have none. */
    private final Map<LightHandle, PlacedLight> byHandle = new HashMap<>();
    /** How many lights each owner has placed, and whether it has been told it reached the cap. */
    private final Map<LightOwner, Tally> tallies = new HashMap<>();
    private final Selection selection;
    private final Ships ships;
    /**
     * How far the frame being drawn falls between two ticks, as the game's timer says at any moment of the frame: read
     * as a mod asks how strongly a light is shown, from its renderer, before the frame's lights are chosen.
     */
    private final DoubleSupplier partialTick;
    /** The blocks the placed lights stand in for, and the lights left standing in for nothing until they rest. */
    private final StandInPlaces standIns = new StandInPlaces();
    private final Set<PlacedLight> restless = new LinkedHashSet<>();
    /**
     * The lights taken away while drawn that still stand in for their blocks as they fade out, letting them go once
     * their fade ends, so that the blocks' warm game light comes back as the light's colour fades rather than at once.
     */
    private final Set<PlacedLight> fadingOut = new LinkedHashSet<>();
    /** What Luminel can do at the moment, read on any thread. */
    private volatile LightStatus status = LightStatus.none();
    /** What mods draw once a frame's light is on the picture. */
    private final AfterLights afterLights = new AfterLights();
    /**
     * Whether the frame's lights are being chosen, while the groups' poses run: a change asked for meanwhile waits in
     * {@link #afterChoice} until the choice is done.
     */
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
     * A registry placing lights given in a ship's plot aboard the ship of {@code ships} that holds them, and telling
     * mods how strongly a light is shown in the frame being drawn by the game's timer, {@code partialTick}: how far
     * that frame falls between two ticks.
     */
    public LightRegistry(Ships ships, DoubleSupplier partialTick) {
        selection = new Selection(ships);
        this.ships = ships;
        this.partialTick = partialTick;
    }

    /**
     * An owner's lights placed, whether its reaching the cap has been logged, which is done once, and for the reports
     * the lights refused past the cap and cleared by a lease running out since the start, and the groups made.
     */
    static final class Tally {
        int lights;
        boolean capLogged;
        int refused;
        int leasedOut;
        int groups;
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
            placed.set(light);
            standIn(placed);
        }
    }

    /**
     * Gives each of the group's lights, in the order placed, the light at its position, a map write that keeps its
     * place and fade; places those beyond the group's lights, as the owner's cap allows, and takes away the group's
     * lights beyond those given. The group's lease starts over, as setting its lights says it is alive.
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
            kept.lights.get(at).set(given.get(at));
            standIn(kept.lights.get(at));
        }
        for (int at = keep; at < given.size(); at++) {
            place(kept, null, given.get(at), 0);
        }
        while (kept.lights.size() > given.size()) {
            PlacedLight beyond = kept.lights.remove(kept.lights.size() - 1);
            byHandle.remove(beyond.handle);
            standForNothing(beyond);
            tallies.get(kept.owner).lights--;
        }
        if (kept.empty()) {
            darken(kept);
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
        tallies.get(placed.group.owner).lights--;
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
    public float shown(LightGroup group, int position) {
        Group kept = groups.get(group);
        boolean held = kept != null && position >= 0 && position < kept.lights.size();
        return held ? kept.lights.get(position).shownThisFrame(fadeStepToNow()) : 0F;
    }

    /**
     * The share of a whole fade the frame being drawn takes the lights on by from the last frame, worked out from the
     * game's timer as {@link #frame} will work it out, so that a light's fade in this frame is known while the mods
     * draw their own fallbacks, before the frame's lights are chosen; none once they are, and none before any frame.
     */
    private float fadeStepToNow() {
        return lastFrame < 0 ? 0F : ticksSinceLastFrame(ticks + partialTick.getAsDouble()) / Selection.FADE_TICKS;
    }

    /** The ticks from the last frame to a frame at {@code now}, in ticks; never fewer than none. */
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
    public void priority(LightGroup group, LightPriority priority) {
        if (choosing) {
            afterChoice.add(() -> priority(group, priority));
            return;
        }
        group(group).priority = priority;
    }

    @Override
    public void follow(LightGroup group, PoseSource pose) {
        if (choosing) {
            afterChoice.add(() -> follow(group, pose));
            return;
        }
        Group kept = group(group);
        kept.follow(pose);
        kept.lights.forEach(this::standIn);
    }

    @Override
    public void lease(LightGroup group, int ticks) {
        if (choosing) {
            afterChoice.add(() -> lease(group, ticks));
            return;
        }
        Group kept = group(group);
        kept.leaseTicks = ticks;
        kept.renew();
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
    public void shadows(LightGroup group, boolean on) {
        if (choosing) {
            afterChoice.add(() -> shadows(group, on));
            return;
        }
        group(group).shadows = on;
    }

    @Override
    public void smooth(LightGroup group, boolean on) {
        if (choosing) {
            afterChoice.add(() -> smooth(group, on));
            return;
        }
        group(group).smooth(on);
    }

    @Override
    public LightStatus status() {
        return status;
    }

    @Override
    public void afterLights(Consumer<LitFrame> drawing) {
        afterLights.add(drawing);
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
        return lit.stream().mapToInt(group -> group.lights.size() + group.flashes.size()).sum();
    }

    /**
     * A client tick: runs every lease down, clearing the groups whose lease runs out, and takes the colours and
     * intensities last set as the smooth groups' latest keyframes, eased to over the tick to come.
     */
    public void tick() {
        ticks++;
        List<Group> runOut = new ArrayList<>();
        for (Group group : lit) {
            if (group.leaseRunsOut()) {
                runOut.add(group);
            } else {
                group.keyframe();
            }
        }
        runOut.forEach(group -> tallies.get(group.owner).leasedOut += group.lights.size() + group.flashes.size());
        runOut.forEach(this::clear);
        restless.removeIf(placed -> placed.settle(ticks, standIns));
    }

    /**
     * Has a light stand in for the blocks it lies in, if it is told to and lies in the level's own blocks: not one in
     * a group that follows a pose, nor one given in the plot of a ship. Its place the same as before, nothing changes.
     */
    private void standIn(PlacedLight placed) {
        boolean stands = placed.light().standsIn() && !placed.group.followsPose()
            && !ships.inPlotGrid(placed.middleX(), placed.middleZ());
        if (placed.standIn(stands, ticks, standIns)) {
            restless.add(placed);
        } else {
            restless.remove(placed);
        }
    }

    /**
     * Has a light taken away stand in for nothing: once its fade ends, if it is drawn and stands in for blocks now, so
     * that their game light comes back as its colour fades; at once otherwise. Its blocks kept meanwhile change nothing
     * the backend works out, and letting them go then works out what letting them go now would have.
     */
    private void standForNothing(PlacedLight placed) {
        restless.remove(placed);
        if (placed.drawn && placed.standInBlocks().length > 0) {
            fadingOut.add(placed);
        } else {
            placed.standIn(false, ticks, standIns);
        }
    }

    /** Has the lights taken away that stood in for their blocks as they faded out let them go once no longer drawn. */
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

    /** The blocks the placed lights stand in for, each as {@link dev.luminel.backend.BlockCells} packs it. */
    public Collection<Long> standInBlocks() {
        return standIns.blocks();
    }

    /** How often the set of blocks the placed lights stand in for has changed: the same count, the same blocks. */
    public int standInVersion() {
        return standIns.version();
    }

    /**
     * The blocks each placed light told to stand in stands in for now, a light an entry, in no order: none for one
     * left standing in for nothing, in a group that follows a pose, aboard a ship or restless.
     */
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
     * The frame's lights for a backend taking {@code maxLights} of the {@code kinds} given, seen from {@code view}:
     * each placed by its group's pose, chosen, ranked and faded as {@link Selection} says; the lights taken away whose
     * fade has ended then let go of the blocks they stood in for. The changes the poses asked for meanwhile are made
     * once the lights are chosen, so they are drawn from the next frame, as any change is.
     */
    public List<? extends DrawnLight> frame(Viewpoint view, int maxLights, Set<Class<? extends Light>> kinds) {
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
            chosen = selection.choose(lit, view, maxLights, kinds, elapsed);
        } finally {
            choosing = false;
        }
        letFadedGo();
        makeChangesAfterChoice();
        return chosen;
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
     * Notes which of the frame's lights the backend showed once it has drawn them, as {@code showed} says of each, for
     * the API's {@code shown}: a backend may hold a light back, as one waiting for its first shadow volume.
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
     * Places a light in a group, known by its handle or, placed by the group's {@code set} or a flash of that many
     * ticks, by none; a group that had no lights is lit and starts its lease over. The light placed, or null when its
     * owner has reached the cap.
     */
    private PlacedLight place(Group group, LightHandle handle, Light light, int flashTicks) {
        Tally tally = tally(group.owner);
        if (tally.lights >= MOST_LIGHTS_PER_OWNER) {
            tally.refused++;
            logCapOnce(group.owner, tally);
            return null;
        }
        tally.lights++;
        if (group.empty()) {
            group.renew();
            group.holdPose();
            lit.add(group);
        }
        PlacedLight placed = new PlacedLight(handle, group, light, flashTicks);
        (flashTicks > 0 ? group.flashes : group.lights).add(placed);
        if (flashTicks == 0) {
            standIn(placed);
        }
        return placed;
    }

    /** Takes every light of a group away, their handles removed; they fade out where they were drawn. */
    private void clear(Group group) {
        Tally tally = tallies.get(group.owner);
        if (tally != null) {
            tally.lights -= group.lights.size() + group.flashes.size();
        }
        group.lights.forEach(placed -> byHandle.remove(placed.handle));
        group.lights.forEach(this::standForNothing);
        group.lights.clear();
        group.flashes.clear();
        darken(group);
    }

    /** Leaves a group without lights unlit, letting go of what of it could keep the API's group alive. */
    private void darken(Group group) {
        lit.remove(group);
        group.letPoseGo();
    }

    /**
     * Takes away the flashes whose time is up by the frame's time {@code now}, in ticks, each fading out where it was
     * drawn, and leaves unlit the groups they emptied; the flashes not yet timed start their time from the last frame,
     * at {@code previous}, once drawn.
     */
    private void expireFlashes(double now, double previous) {
        Iterator<Group> groups = lit.iterator();
        while (groups.hasNext()) {
            Group group = groups.next();
            tallies.get(group.owner).lights -= group.expireFlashes(now, previous);
            if (group.empty()) {
                groups.remove();
                group.letPoseGo();
            }
        }
    }

    /** Tells the log, the first time only, that an owner has reached the cap and its lights go unplaced. */
    private static void logCapOnce(LightOwner owner, Tally tally) {
        if (!tally.capLogged) {
            tally.capLogged = true;
            Luminel.LOGGER.warn("{} has {} lights placed, the most one mod may have at once; Luminel places no more of"
                + " its lights until some are taken away. A mod with this many has most likely lost track of lights it"
                + " no longer removes.", owner.modId(), MOST_LIGHTS_PER_OWNER);
        }
    }
}

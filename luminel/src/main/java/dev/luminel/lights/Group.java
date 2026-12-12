package dev.luminel.lights;

import dev.luminel.Luminel;
import dev.luminel.api.AbstractLightGroup;
import dev.luminel.api.LightKey;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightPriority;
import dev.luminel.api.PoseSource;
import dev.luminel.api.engine.GroupSettings;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;

/**
 * What the registry keeps of a group of the API: its owner, lights and flashes, its lights by key, priority, pose,
 * lease, shadows, smoothing and whether it shares keys.
 *
 * <p>The registry keys records weakly by the API's group, so a record must not hold that group while it has no light.
 * A pose may (one following a block entity holds the block entity, which holds its group), so the pose is held
 * strongly only while the group has lights, and weakly otherwise.
 */
final class Group {
    final LightOwner owner;
    /** Its number among its owner's groups, from 1 in the order made, by which the reports tell them apart. */
    final int number;
    /** The API's group, held weakly, as the registry makes the record; null for one a test makes. */
    ApiGroup api;
    /** The group's lights still placed, in the order they were placed, which is their index for its set. */
    final List<PlacedLight> lights = new ArrayList<>();
    /** Its lights given by key, by their keys: every light of a group given its lights so, none otherwise. */
    final Map<Object, PlacedLight> byKey = new HashMap<>();
    /** Its lights taken away by key waiting under their keys while it shares none; the owner's hold them otherwise. */
    final Map<Object, PlacedLight> waiting = new HashMap<>();
    /** How many sets by key it has had, the last of which each light it gave is stamped with. */
    int keyedSets;
    /** Its sets by key in a row that kept none of its keys and gave others, and whether that has been logged. */
    int movedSets;
    boolean movingLogged;
    /** The group's flashes still lit, apart from its lights, as they hold no index among them. */
    final List<PlacedLight> flashes = new ArrayList<>();
    /** Its lights and flashes in play, not set aside ({@link InPlay}), in no order. */
    final List<PlacedLight> playing = new ArrayList<>();
    LightPriority priority;
    /** The pose the lights follow while the group has lights, or null when they are in world coordinates. */
    private PoseSource pose;
    /** The pose given, held weakly, for the group to follow again once it has lights; null for none. */
    private WeakReference<PoseSource> given;
    /** The pose this frame, from the group's own coordinates to the world's. */
    final Matrix4d localToWorld = new Matrix4d();
    /** Whether the group is shown this frame: false while its pose hides it, or throws. */
    boolean shown = true;
    /** A cap selection already placed the whole group for this frame, including any lights brought back. */
    private long allPlacedAt = -1;
    /** Whether the pose has thrown and been logged, which is done once for the group. */
    private boolean poseFailureLogged;
    /** The lease's length in ticks, or 0 for none, and the ticks left before it runs out. */
    private int leaseTicks;
    private int ticksLeft;
    /** Whether solid blocks stop its lights, where the backend draws shadows ({@link AbstractLightGroup#shadows}). */
    boolean shadows;
    /** Whether it eases its smooth lights' color and intensity between ticks ({@link AbstractLightGroup#smooth}). */
    boolean smooth;
    /** Whether lights taken away by key pass between it and the owner's groups sharing keys too. */
    boolean sharesKeys;

    /** A group's record with the settings every group starts with, {@link GroupSettings#defaults()}. */
    Group(LightOwner owner, int number) {
        this.owner = owner;
        this.number = number;
        take(GroupSettings.defaults());
    }

    /** A cap selection places all lights once, so gathering can reuse the same pose and positions. */
    boolean place(float partialTick, Ships ships, long frame, boolean all) {
        if (allPlacedAt == frame) {
            return shown;
        }
        if (all) {
            allPlacedAt = frame;
        }
        if (askPose(partialTick)) {
            placeEach(all ? lights : playing, ships, partialTick);
            if (all) {
                placeEach(flashes, ships, partialTick);
            }
        }
        return shown;
    }

    /** Asks the pose, if the group follows one, where the group is this frame; whether it is shown. */
    private boolean askPose(float partialTick) {
        shown = pose == null || poseShows(partialTick);
        return shown;
    }

    private void placeEach(List<PlacedLight> placing, Ships ships, float partialTick) {
        Matrix4dc byPose = pose == null ? null : localToWorld;
        for (int at = 0; at < placing.size(); at++) {
            placing.get(at).place(byPose, ships, partialTick);
        }
    }

    /**
     * Asks the pose where the group is this frame and whether it is shown. A pose is another mod's code, so one that
     * throws hides only its group, is logged once, and is asked again each frame.
     */
    private boolean poseShows(float partialTick) {
        try {
            return pose.pose(partialTick, localToWorld.identity());
        } catch (Exception | LinkageError failure) {
            if (!poseFailureLogged) {
                poseFailureLogged = true;
                Luminel.LOGGER.error("A light pose of {} threw; its group is hidden while it does", owner.modId(),
                    failure);
            }
            return false;
        }
    }

    /** Takes the settings given, keeping those they do not give. */
    void take(GroupSettings settings) {
        if (settings.priority() != null) {
            priority = settings.priority();
        }
        if (settings.givesPose()) {
            follow(settings.pose());
        }
        if (settings.leaseTicks() != null) {
            leaseTicks = settings.leaseTicks();
            renew();
        }
        if (settings.shadows() != null) {
            shadows = settings.shadows();
        }
        if (settings.smooth() != null) {
            smooth(settings.smooth());
        }
        if (settings.shareKeys() != null) {
            sharesKeys = settings.shareKeys();
        }
    }

    /**
     * Whether a light of the other group may pass to this one by that key: alike in shadows and in following a pose or
     * not, and by a place ({@link LightKey}) only under the same pose, as one moving thing's place is not another's.
     */
    boolean alike(Group other, Object key) {
        return unlikeness(other, key) == null;
    }

    /** How the two groups are unlike for a light passing by that key ({@link #alike}), for the log; null if alike. */
    String unlikeness(Group other, Object key) {
        if (shadows != other.shadows) {
            return "one has shadows and the other not";
        }
        if (followsPose() != other.followsPose()) {
            return "one follows a pose and the other not";
        }
        if (key instanceof LightKey && givenPose() != other.givenPose()) {
            return "they follow different pose objects, and the key is a place (LightKey)";
        }
        return null;
    }

    /** Has the group's lights follow the pose given, or stay in world coordinates for null. */
    private void follow(PoseSource followed) {
        given = followed == null ? null : new WeakReference<>(followed);
        pose = empty() ? null : followed;
    }

    /** Whether the group was given a pose to follow, its lights then in the pose's own coordinates. */
    boolean followsPose() {
        return given != null;
    }

    /** The pose given while the mod still holds it, or null for world coordinates. */
    PoseSource givenPose() {
        return given == null ? null : given.get();
    }

    /** Holds the pose given strongly, as the group is lit, so that it follows it while it has lights. */
    void holdPose() {
        pose = given == null ? null : given.get();
    }

    /** Lets the pose go but for the weak hold, as the group is left without lights, so the record holds no key. */
    void letPoseGo() {
        pose = null;
    }

    /**
     * Sets whether its smooth lights are eased between ticks; no longer, each is drawn as last set from the next
     * frame.
     */
    private void smooth(boolean on) {
        smooth = on;
        if (!on) {
            lights.forEach(PlacedLight::snap);
        }
    }

    /** Starts the lease over, if there is one. */
    void renew() {
        ticksLeft = leaseTicks;
    }

    /** Whether the group has a lease, which clears it unless renewed in time. */
    boolean leased() {
        return leaseTicks > 0;
    }

    /** The lease's length in ticks, or 0 for none. */
    int leaseTicks() {
        return leaseTicks;
    }

    /** Runs the lease down a tick; an empty group kept for a key must also expire. */
    boolean leaseRunsOut() {
        return ticksLeft > 0 && --ticksLeft == 0;
    }

    /** Whether the group has neither lights nor flashes placed. */
    boolean empty() {
        return lights.isEmpty() && flashes.isEmpty();
    }

    /** The API's group as its record holds it: weakly, noted in the registry's queue once the mod lets it go. */
    static final class ApiGroup extends WeakReference<AbstractLightGroup> {
        final Group record;

        ApiGroup(AbstractLightGroup group, Group record, ReferenceQueue<AbstractLightGroup> letGo) {
            super(group, letGo);
            this.record = record;
        }
    }

    /**
     * Starts the time of flashes not yet timed ({@link PlacedLight#startFlashTime}) and takes away those whose time is
     * up by {@code now}, in ticks, handing each to {@code gone}.
     */
    void expireFlashes(double now, double previous, Consumer<PlacedLight> gone) {
        Iterator<PlacedLight> lit = flashes.iterator();
        while (lit.hasNext()) {
            PlacedLight flash = lit.next();
            if (flash.goesAt < 0) {
                flash.startFlashTime(now, previous);
            } else if (now >= flash.goesAt) {
                lit.remove();
                gone.accept(flash);
            }
        }
    }
}

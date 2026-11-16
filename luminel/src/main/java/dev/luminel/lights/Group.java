package dev.luminel.lights;

import dev.luminel.Luminel;
import dev.luminel.api.LightEngine.GroupSettings;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightPriority;
import dev.luminel.api.PoseSource;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.Consumer;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;

/**
 * What the registry keeps of a group of the API: its owner, its lights and flashes, how they rank, the pose they
 * follow, the lease that keeps them, with how many ticks of it are left, whether solid blocks stop them, and whether
 * their colour and intensity are eased between ticks.
 *
 * <p>The registry keeps each group's record by the API's group, weakly, so that a group the mod lets go is let go
 * here too; so the record holds nothing that may hold the API's group while the group has no light. A pose may: one
 * following a block entity holds the block entity, which holds its group. The record holds the pose strongly only
 * while the group has lights, which keep it alive anyway until they are cleared or their lease runs out, and weakly
 * while it has none, the API's group holding it for as long as the mod keeps the group.
 */
final class Group {
    final LightOwner owner;
    /** Its number among its owner's groups, from 1 in the order made, by which the reports tell them apart. */
    final int number;
    /** The group's lights still placed, in the order they were placed, which is their position for its set. */
    final List<PlacedLight> lights = new ArrayList<>();
    /** The group's flashes still lit, apart from its lights, as they hold no position among them. */
    final List<PlacedLight> flashes = new ArrayList<>();
    /**
     * Its lights and flashes in play, not set aside ({@link InPlay}), in no order: those each frame places and looks
     * at, the group walked while it has any.
     */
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
    /** Whether the pose has thrown and been logged, which is done once for the group. */
    private boolean poseFailureLogged;
    /** The lease's length in ticks, or 0 for none, and the ticks left before it runs out. */
    private int leaseTicks;
    private int ticksLeft;
    /** Whether solid blocks stop the group's lights, where the backend draws shadows ({@link LightGroup#shadows}). */
    boolean shadows;
    /** Whether the group's lights' colour and intensity are eased between ticks ({@link LightGroup#smooth}). */
    boolean smooth;

    /** A group's record with the settings every group starts with, {@link GroupSettings#defaults()}. */
    Group(LightOwner owner, int number) {
        this.owner = owner;
        this.number = number;
        take(GroupSettings.defaults());
    }

    /**
     * Places the group's lights in play for this frame, by its pose if it follows one, else each where it was put or
     * aboard the ship of {@code ships} whose plot it is given in, a light given in a ship's plot lying aboard it either
     * way; whether the group is shown.
     */
    boolean place(float partialTick, Ships ships) {
        if (askPose(partialTick)) {
            placeEach(playing, ships, partialTick);
        }
        return shown;
    }

    /** Places all the group's lights for this frame, those set aside too, as {@link #place} does; whether shown. */
    boolean placeAll(float partialTick, Ships ships) {
        if (askPose(partialTick)) {
            placeEach(lights, ships, partialTick);
            placeEach(flashes, ships, partialTick);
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
     * Asks the pose where the group is this frame and whether it is shown. The pose is another mod's code, run in the
     * middle of drawing the frame, so one that throws hides its group, as a pose saying false does, and every other
     * group still draws; the first failure is logged with the owner's mod id, and the pose is asked again each frame.
     */
    private boolean poseShows(float partialTick) {
        try {
            return pose.pose(partialTick, localToWorld.identity());
        } catch (RuntimeException | LinkageError failure) {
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
        if (settings.leaseTicks() > 0) {
            leaseTicks = settings.leaseTicks();
            renew();
        }
        if (settings.shadows() != null) {
            shadows = settings.shadows();
        }
        if (settings.smooth() != null) {
            smooth(settings.smooth());
        }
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

    /** Sets whether the lights are eased between ticks; no longer, each is drawn as last set from the next frame. */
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

    /** Runs the lease down a tick; whether it ran out with lights still placed. */
    boolean leaseRunsOut() {
        return leaseTicks > 0 && !empty() && --ticksLeft <= 0;
    }

    /** Whether the group has neither lights nor flashes placed. */
    boolean empty() {
        return lights.isEmpty() && flashes.isEmpty();
    }

    /**
     * Times the group's flashes by the frame's time {@code now} and the last frame's, {@code previous}, in ticks: one
     * not yet timed starts its time once it has been drawn ({@link PlacedLight#startFlashTime}), and one whose time is
     * up is taken away, to fade out where it was drawn, and handed to {@code gone}.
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

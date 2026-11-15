package dev.luminel.lights;

import dev.luminel.Luminel;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightPriority;
import dev.luminel.api.PoseSource;
import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;

/**
 * What the registry keeps of a group of the API: its owner, its lights, how they rank, the pose they follow, the
 * lease that keeps them, with how many ticks of it are left, and whether solid blocks stop them.
 */
final class Group {
    final LightOwner owner;
    /** The group's lights still placed, in the order they were placed, which is their position for its set. */
    final List<PlacedLight> lights = new ArrayList<>();
    LightPriority priority = LightPriority.NORMAL;
    /** The pose the lights follow, or null when they are in world coordinates. */
    PoseSource pose;
    /** The pose this frame, from the group's own coordinates to the world's. */
    final Matrix4d localToWorld = new Matrix4d();
    /** Whether the group is shown this frame: false while its pose hides it, or throws. */
    boolean shown = true;
    /** Whether the pose has thrown and been logged, which is done once for the group. */
    private boolean poseFailureLogged;
    /** The lease's length in ticks, or 0 for none, and the ticks left before it runs out. */
    int leaseTicks;
    int ticksLeft;
    /**
     * Whether solid blocks stop the group's lights, where the backend draws shadows: on until the group says otherwise,
     * as {@link LightGroup#shadows} promises every mod; the one place that default is held.
     */
    boolean shadows = true;

    Group(LightOwner owner) {
        this.owner = owner;
    }

    /**
     * Places the group's lights for this frame, by its pose if it follows one, else each where it was put or aboard
     * the ship of {@code ships} whose plot it is given in; whether the group is shown.
     */
    boolean place(float partialTick, Ships ships) {
        shown = pose == null || poseShows(partialTick);
        if (shown) {
            Matrix4dc byPose = pose == null ? null : localToWorld;
            lights.forEach(light -> light.place(byPose, ships));
        }
        return shown;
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

    /** Starts the lease over, if there is one. */
    void renew() {
        ticksLeft = leaseTicks;
    }

    /** Runs the lease down a tick; whether it ran out with lights still placed. */
    boolean leaseRunsOut() {
        return leaseTicks > 0 && !lights.isEmpty() && --ticksLeft <= 0;
    }
}

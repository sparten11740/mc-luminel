package dev.luminel.lights;

import dev.luminel.api.LightOwner;
import dev.luminel.api.LightPriority;
import dev.luminel.api.PoseSource;
import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4d;

/**
 * What the registry keeps of a group of the API: its owner, its lights, how they rank, the pose they follow and the
 * lease that keeps them, with how many ticks of it are left.
 */
final class Group {
    final LightOwner owner;
    /** The group's lights still placed. */
    final List<PlacedLight> lights = new ArrayList<>();
    LightPriority priority = LightPriority.NORMAL;
    /** The pose the lights follow, or null when they are in world coordinates. */
    PoseSource pose;
    /** The pose this frame, from the group's own coordinates to the world's. */
    final Matrix4d localToWorld = new Matrix4d();
    /** Whether the group is shown this frame: false while its pose hides it. */
    boolean shown = true;
    /** The lease's length in ticks, or 0 for none, and the ticks left before it runs out. */
    int leaseTicks;
    int ticksLeft;

    Group(LightOwner owner) {
        this.owner = owner;
    }

    /** Places the group's lights for this frame, by its pose if it follows one; whether it is shown. */
    boolean place(float partialTick) {
        shown = pose == null || pose.pose(partialTick, localToWorld.identity());
        if (shown) {
            lights.forEach(light -> light.place(pose == null ? null : localToWorld));
        }
        return shown;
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

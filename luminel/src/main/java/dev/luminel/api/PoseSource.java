package dev.luminel.api;

import org.joml.Matrix4d;

/**
 * Where a moving thing is this frame, for a group whose lights move with it ({@link LightGroup#follow}): a
 * contraption, a ship or anything else whose lights are given in its own coordinates. It is asked once a frame, just
 * before the lights are drawn, and the group's lights are placed by the pose it gives, so they keep up with the thing
 * between ticks. It is the one type of the API that mods implement, and it never gains a method they must write.
 */
@FunctionalInterface
public interface PoseSource {
    /**
     * Writes into {@code localToWorld}, which comes as the identity, the transform from the group's own coordinates in
     * blocks to world coordinates, as it is {@code partialTick} of the way from the last tick to the next, and says
     * whether the group is shown: false hides its lights (they fade out) until a later frame says true.
     */
    boolean pose(float partialTick, Matrix4d localToWorld);
}

package dev.luminel.api;

import org.joml.Matrix4d;

/**
 * Maps a moving group's local coordinates into the world. Luminel asks just before drawing lights each frame, even
 * when the game skips the object's own renderer. Keep setting and renewing lights on client ticks. This interface
 * stays usable as a lambda.
 *
 * <p>For example, interpolate a moving entity's position and hide its lights when it disappears.
 *
 * <pre>{@code
 * public boolean pose(float partialTick, Matrix4d localToWorld) {
 *     localToWorld.translation(entity.xo + (entity.getX() - entity.xo) * partialTick,
 *         entity.yo + (entity.getY() - entity.yo) * partialTick,
 *         entity.zo + (entity.getZ() - entity.zo) * partialTick);
 *     return !entity.isRemoved();
 * }
 * }</pre>
 */
@FunctionalInterface
public interface PoseSource {
    /**
     * Writes the local-to-world transform in blocks into the supplied identity matrix. Use the fraction of a tick in
     * {@code partialTick}. Return false to fade the group out until a later call returns true. If the callback throws
     * an exception or a {@link LinkageError}, Luminel hides the group for this frame and logs the failure once
     * per group.
     *
     * <p>This runs on the main thread. Light changes made here take effect next frame. Until then the group and
     * handles report the previous values.
     */
    boolean pose(float partialTick, Matrix4d localToWorld);
}

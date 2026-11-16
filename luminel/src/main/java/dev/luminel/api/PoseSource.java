package dev.luminel.api;

import org.joml.Matrix4d;

/**
 * Where a moving thing is this frame, for a group whose lights move with it ({@link LightGroup#follow}): a
 * contraption, a ship or anything else whose lights are given in its own coordinates. It is asked once a frame, just
 * before the lights are drawn, and the group's lights are placed by the pose it gives, so they keep up with the thing
 * between ticks. It is the one type of the API that mods implement, and it never gains a method they must write.
 *
 * <p>A pose following an entity places its lights where the entity is drawn this frame, {@code partialTick} of the
 * way from where it was last tick to where it is now, and hides them once it is gone:
 *
 * <pre>{@code
 * public boolean pose(float partialTick, Matrix4d localToWorld) {
 *     localToWorld.translation(entity.xo + (entity.getX() - entity.xo) * partialTick,
 *         entity.yo + (entity.getY() - entity.yo) * partialTick,
 *         entity.zo + (entity.getZ() - entity.zo) * partialTick);
 *     return !entity.isRemoved();
 * }
 * }</pre>
 *
 * Asked each frame whether its group is drawn or not, a pose keeps the lights with the thing even while the thing's
 * own renderer is culled. It is all Luminel asks each frame: the group's lights are set and renewed from the thing's
 * client tick, as every group's are, never from its renderer.
 */
@FunctionalInterface
public interface PoseSource {
    /**
     * Writes into {@code localToWorld}, which comes as the identity, the transform from the group's own coordinates in
     * blocks to world coordinates, as it is {@code partialTick} of the way from the last tick to the next, and says
     * whether the group is shown: false hides its lights (they fade out) until a later frame says true. It is asked on
     * the client's main thread. A pose that throws hides its group as false does, and the log names the mod once, so
     * one mod's mistake never stops the frame for the others. A pose may change lights, as one finding its thing gone
     * may clear its group: the change is made once the frame's lights are chosen, so it is drawn from the next frame,
     * and until then what a group or handle reads back is as it was.
     */
    boolean pose(float partialTick, Matrix4d localToWorld);
}

package dev.luminel.api;

import org.joml.Matrix4d;

/**
 * Where a moving thing is this frame, for a group whose lights are given in its own coordinates
 * ({@link AbstractLightGroup#follow}): a contraption, a ship, an entity. It is asked once a frame, just before the
 * lights are drawn, so they keep up with the thing between ticks even while its own renderer is culled; the lights
 * themselves are still set and renewed from the thing's client tick. It is the one type mods implement, and it never
 * gains a method they must write.
 *
 * <p>A pose following an entity, hiding its lights once it is gone:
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
     * Writes into {@code localToWorld}, which comes as the identity, the transform from the group's coordinates in
     * blocks to the world's, {@code partialTick} of the way from the last tick to the next; false hides the lights
     * (they fade out) until a later frame says true. Asked on the client's main thread; a pose that throws hides its
     * group, and the log names the mod once. A pose may change lights, such as clearing its group once its thing is
     * gone: the change is drawn from the next frame, and until then the group and its handles read back as before.
     */
    boolean pose(float partialTick, Matrix4d localToWorld);
}

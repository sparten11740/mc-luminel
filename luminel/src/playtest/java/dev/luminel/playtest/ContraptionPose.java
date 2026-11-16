package dev.luminel.playtest;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.luminel.api.PoseSource;
import java.lang.reflect.Method;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;

/**
 * The pose a mod gives for lights on one of Create's moving contraptions, in the contraption's own coordinates, as the
 * guide's example builds it: where the contraption's entity is drawn this frame, then the transform Create's own
 * renderer draws its blocks by. Create is reached by reflection, as nothing here is compiled against it.
 */
final class ContraptionPose implements PoseSource {
    /** The class of every contraption's entity, and its calls: the renderer's transform, and a place in the world. */
    private static final String ENTITY = "com.simibubi.create.content.contraptions.AbstractContraptionEntity";
    private static final String LOCAL_TRANSFORMS = "applyLocalTransforms";
    private static final String TO_WORLD = "toGlobalVector";
    /** How far from the place asked for a contraption's entity is looked for, in blocks. */
    private static final double NEAR_BLOCKS = 16;

    private final Entity contraption;
    private final Method localTransforms;
    private final Method toWorld;

    /** The pose of a contraption by its entity, one of Create's. */
    ContraptionPose(Entity contraption) throws ReflectiveOperationException {
        Class<?> entity = Class.forName(ENTITY);
        this.contraption = contraption;
        localTransforms = entity.getMethod(LOCAL_TRANSFORMS, PoseStack.class, float.class);
        toWorld = entity.getMethod(TO_WORLD, Vec3.class, float.class);
    }

    /** The pose of the contraption whose entity is nearest a place in the level; null where none is near. */
    static ContraptionPose nearest(ClientLevel level, Vec3 at) throws ReflectiveOperationException {
        Class<?> entity = Class.forName(ENTITY);
        Entity nearest = null;
        double least = NEAR_BLOCKS * NEAR_BLOCKS;
        for (Entity candidate : level.entitiesForRendering()) {
            if (entity.isInstance(candidate) && candidate.distanceToSqr(at) <= least) {
                nearest = candidate;
                least = candidate.distanceToSqr(at);
            }
        }
        return nearest == null ? null : new ContraptionPose(nearest);
    }

    @Override
    public boolean pose(float partialTick, Matrix4d localToWorld) {
        PoseStack local = new PoseStack();
        try {
            localTransforms.invoke(contraption, local, partialTick);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        localToWorld.translation(lerp(partialTick, contraption.xo, contraption.getX()),
                lerp(partialTick, contraption.yo, contraption.getY()),
                lerp(partialTick, contraption.zo, contraption.getZ()))
            .mul(new Matrix4d(local.last().pose()));
        return !contraption.isRemoved();
    }

    /** Where Create itself says a place given in the contraption's coordinates is in the world as of this tick. */
    Vec3 inWorld(Vec3 local) throws ReflectiveOperationException {
        return (Vec3) toWorld.invoke(contraption, local, 1F);
    }

    private static double lerp(float partialTick, double from, double to) {
        return from + (to - from) * partialTick;
    }
}

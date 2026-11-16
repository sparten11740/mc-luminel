package dev.luminel.examples;

import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.PoseSource;
import java.util.List;
import org.joml.Matrix4d;

/** A lamp's light on a moving Create contraption, kept in the context Create hands the lamp's MovementBehaviour. */
final class ContraptionLamp implements PoseSource {
    private final AbstractContraptionEntity contraption;
    private final LightGroup light = LuminelApi.owner("mymod").group().lease(20);

    private ContraptionLamp(AbstractContraptionEntity contraption) {
        this.contraption = contraption;
        light.follow(this);
    }

    /** From MovementBehaviour.tick: a light in the middle of the block, in the contraption's coordinates. */
    static void tick(MovementContext context) {
        if (!LuminelCheck.lightsIn(context.world)) {
            return;
        }
        if (!(context.temporaryData instanceof ContraptionLamp)) {
            context.temporaryData = new ContraptionLamp(context.contraption.entity);
        }
        BlockPos pos = context.localPos;
        ((ContraptionLamp) context.temporaryData).light.set(List.of(PointLight.at(pos.getX() + 0.5,
            pos.getY() + 0.5, pos.getZ() + 0.5).colour(0xFFAA33).reach(Light.reachOfLevel(14))));
    }

    /** Where Create draws the contraption this frame: where its entity is, then its renderer's own transform. */
    @Override
    public boolean pose(float partialTick, Matrix4d localToWorld) {
        PoseStack local = new PoseStack();
        contraption.applyLocalTransforms(local, partialTick);
        localToWorld.translation(lerp(partialTick, contraption.xo, contraption.getX()),
                lerp(partialTick, contraption.yo, contraption.getY()),
                lerp(partialTick, contraption.zo, contraption.getZ()))
            .mul(new Matrix4d(local.last().pose()));
        return !contraption.isRemoved();
    }

    private static double lerp(float partialTick, double from, double to) {
        return from + (to - from) * partialTick;
    }
}

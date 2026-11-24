package dev.luminel.platform.neoforge.mixin;

import dev.luminel.render.LevelProjection;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Hands {@link LevelProjection} the projection the game draws the level through each frame, as it writes it for the
 * GPU, view bobbing and the screen's effects in it, which no loader's event carries. Not required: should the call
 * change, no light is left out for lying off the screen.
 */
@Mixin(GameRenderer.class)
abstract class LevelProjectionMixin {
    /** The level's projection buffer written from the matrix, by its full signature, as this version has it. */
    //? if <26.1 {
    private static final String LEVEL_BUFFER = "Lnet/minecraft/client/renderer/PerspectiveProjectionMatrixBuffer;"
        + "getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/blaze3d/buffers/GpuBufferSlice;";
    //?}
    //? if >=26.1 && <26.3 {
    /*private static final String LEVEL_BUFFER = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;"
        + "getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/blaze3d/buffers/GpuBufferSlice;";
    *///?}
    //? if >=26.3 {
    /*private static final String LEVEL_BUFFER = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;"
        + "getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;";
    *///?}

    @ModifyArg(method = "renderLevel", require = 0, at = @At(value = "INVOKE", target = LEVEL_BUFFER, ordinal = 0))
    private Matrix4f luminel$levelProjection(Matrix4f projection) {
        LevelProjection.handOver(projection);
        return projection;
    }
}

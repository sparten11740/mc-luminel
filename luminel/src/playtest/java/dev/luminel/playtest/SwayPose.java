package dev.luminel.playtest;

import dev.luminel.api.PoseSource;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4d;

/**
 * A pose swaying the script's lights to and fro along x by {@code blocks} over {@code ticks}, moved once a client tick
 * as a mod setting its lights from its tick would: lights always on the move, for timing their volumes.
 */
record SwayPose(double blocks, int ticks) implements PoseSource {
    @Override
    public boolean pose(float partialTick, Matrix4d localToWorld) {
        long tick = Minecraft.getInstance().level == null ? 0 : Minecraft.getInstance().level.getGameTime();
        localToWorld.translation(blocks * Math.sin(2 * Math.PI * (tick % ticks) / ticks), 0, 0);
        return true;
    }
}

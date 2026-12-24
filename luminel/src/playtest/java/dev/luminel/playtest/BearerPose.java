package dev.luminel.playtest;

import dev.luminel.api.PoseSource;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;

/**
 * A pose having the player bear the script's lights, as a mod's headlamp or held light is borne: read from their feet
 * and turned as they look, {@code turning} degrees a second besides, moved each frame, until held where they were.
 */
final class BearerPose implements PoseSource {
    private static final double TICKS_A_SECOND = 20;

    private final double turning;
    private final Matrix4d last = new Matrix4d();
    private boolean held;

    BearerPose(double turning) {
        this.turning = turning;
    }

    @Override
    public boolean pose(float partialTick, Matrix4d localToWorld) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (!held && player != null) {
            Vec3 feet = player.getPosition(partialTick);
            double turned = turning * (player.level().getGameTime() + partialTick) / TICKS_A_SECOND;
            last.translation(feet.x, feet.y, feet.z)
                .rotateY(-Math.toRadians(player.getViewYRot(partialTick) + turned));
        }
        localToWorld.set(last);
        return true;
    }

    /** Leaves the lights where they were last drawn; the place there of the bearer's feet, x, y and z. */
    List<Double> hold() {
        held = true;
        return List.of(last.m30(), last.m31(), last.m32());
    }
}

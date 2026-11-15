package dev.luminel.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.luminel.LuminelClient;
import dev.luminel.backend.Frame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;

/**
 * Hands the client the frame of the level its lights are drawn in, on the game's main render target, for both
 * loaders' wiring alike: the game renderer holds the main target from 26.2, the game itself before.
 */
public final class LevelFrame {
    private LevelFrame() {
    }

    /**
     * Draws the lights on the main target, as seen through that view matrix from that camera position, the lights
     * within the frustum the game culled the level by ranked first.
     */
    public static void draw(LuminelClient client, Matrix4fc modelView, Vec3 cameraPos, Frustum cullFrustum) {
        Minecraft minecraft = Minecraft.getInstance();
        //? if <26.2 {
        RenderTarget target = minecraft.getMainRenderTarget();
        //?} else
        /*RenderTarget target = minecraft.gameRenderer.mainRenderTarget();*/
        client.drawFrame(new Frame(modelView, cameraPos, target, cullFrustum),
            minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false));
    }
}

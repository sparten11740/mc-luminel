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
 * loaders' wiring alike: the game renderer holds the main target from 26.2, the game itself before. It is handed over
 * twice a frame: before the level is drawn, for a backend drawing inside a shader pack and the debug overlay's lines,
 * and once the world the lights light is drawn, for every other backend.
 */
public final class LevelFrame {
    private LevelFrame() {
    }

    /**
     * Draws the lights on the main target, as seen through that view matrix from that camera position, the lights
     * within the frustum the game culled the level by ranked first.
     */
    public static void draw(LuminelClient client, Matrix4fc modelView, Vec3 cameraPos, Frustum cullFrustum) {
        client.drawFrame(frame(modelView, cameraPos, cullFrustum), partialTick());
    }

    /**
     * Hands the client the frame before the level is drawn, as the level's render state is extracted, for a backend
     * drawing inside a shader pack, which the pack reads while it draws the level.
     */
    public static void beforeLevel(LuminelClient client, Matrix4fc modelView, Vec3 cameraPos, Frustum cullFrustum) {
        client.beforeLevel(frame(modelView, cameraPos, cullFrustum), partialTick());
        DebugLines.draw(client);
    }

    private static Frame frame(Matrix4fc modelView, Vec3 cameraPos, Frustum cullFrustum) {
        Minecraft minecraft = Minecraft.getInstance();
        //? if <26.2 {
        RenderTarget target = minecraft.getMainRenderTarget();
        //?} else
        /*RenderTarget target = minecraft.gameRenderer.mainRenderTarget();*/
        return new Frame(modelView, cameraPos, target, cullFrustum);
    }

    /** How far this frame falls between two ticks. */
    private static float partialTick() {
        return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
    }
}

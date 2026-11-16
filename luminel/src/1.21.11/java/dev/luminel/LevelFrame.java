package dev.luminel;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.luminel.backend.Frame;
import dev.luminel.render.DebugLines;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;

/**
 * Hands the client the frame of the level its lights are drawn in, on the game's main render target, at the moments
 * both loaders' wiring hands over, and decides at which of them the lights are drawn: the game renderer holds the main
 * target from 26.2, the game itself before. Each moment is seen through that view matrix from that camera position,
 * the lights within the frustum the game culled the level by ranked first.
 */
public final class LevelFrame {
    private LevelFrame() {
    }

    /**
     * Before the level is drawn, as its render state is extracted: hands the frame to a backend drawing inside a shader
     * pack, which the pack reads while it draws the level, and the debug overlay's lines to the game's gizmos.
     */
    public static void beforeLevel(LuminelClient client, Matrix4fc modelView, Vec3 cameraPos, Frustum cullFrustum) {
        client.beforeLevel(frame(modelView, cameraPos, cullFrustum));
        DebugLines.draw(client.debug(), client.registry());
    }

    /**
     * Once the opaque world is on the main target (on 26.3 once the game's one main render pass has closed, the first
     * moment another pass may read its depth): draws the lights, unless a shader pack is in use, whose own passes
     * would paint over them.
     */
    public static void atOpaque(LuminelClient client, Matrix4fc modelView, Vec3 cameraPos, Frustum cullFrustum) {
        if (!client.shaderPackInUse()) {
            client.drawFrame(frame(modelView, cameraPos, cullFrustum));
        }
    }

    /** Once the whole level is drawn: draws the lights over a shader pack's finished picture, while one is in use. */
    public static void afterLevel(LuminelClient client, Matrix4fc modelView, Vec3 cameraPos, Frustum cullFrustum) {
        if (client.shaderPackInUse()) {
            client.drawFrame(frame(modelView, cameraPos, cullFrustum));
        }
    }

    private static Frame frame(Matrix4fc modelView, Vec3 cameraPos, Frustum cullFrustum) {
        Minecraft minecraft = Minecraft.getInstance();
        //? if <26.2 {
        RenderTarget target = minecraft.getMainRenderTarget();
        //?} else
        /*RenderTarget target = minecraft.gameRenderer.mainRenderTarget();*/
        return new Frame(modelView, cameraPos, target, cullFrustum);
    }
}

package dev.luminel;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.luminel.backend.Frame;
import dev.luminel.render.DebugLines;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;

/**
 * Hands the client the frame of the level on the main render target at the moments the loaders' wiring hands over,
 * and decides at which the lights are drawn.
 */
public final class LevelFrame {
    private LevelFrame() {
    }

    /**
     * As the level's render state is extracted: hands the frame to a backend drawing inside a shader pack, and the
     * debug overlay's lines to the game's gizmos.
     */
    public static void beforeLevel(LuminelClient client, Matrix4fc modelView, Vec3 cameraPos, Frustum cullFrustum) {
        client.beforeLevel(frame(modelView, cameraPos, cullFrustum));
        DebugLines.draw(client.debug(), client.registry());
    }

    /**
     * Once the opaque world is drawn (on 26.3 once the game's one main render pass has closed, the first moment its
     * depth can be read): draws the lights unless a shader pack, whose passes would paint over them, is in use.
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

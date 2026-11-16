package dev.luminel;

import dev.luminel.backend.Frame;
import dev.luminel.render.DebugLines;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;

/**
 * Hands the client the frame of the level its lights are drawn in, on the game's main render target, at the moments
 * both loaders' wiring hands over, and decides at which of them the lights are drawn. Each moment is seen through that
 * view matrix from that camera position, the lights within the frustum the game culled the level by ranked first.
 */
public final class LevelFrame {
    private LevelFrame() {
    }

    /**
     * Before the terrain is drawn: hands the frame to a backend drawing inside a shader pack, which the pack reads
     * while it draws the level.
     */
    public static void beforeLevel(LuminelClient client, Matrix4fc modelView, Vec3 cameraPos, Frustum cullFrustum) {
        client.beforeLevel(frame(modelView, cameraPos, cullFrustum));
    }

    /**
     * Once the opaque world, entities and block entities included, is on the main target: draws the lights, unless a
     * shader pack is in use, whose own passes would paint over them, and the debug overlay's lines.
     */
    public static void atOpaque(LuminelClient client, Matrix4fc modelView, Vec3 cameraPos, Frustum cullFrustum) {
        if (!client.shaderPackInUse()) {
            client.drawFrame(frame(modelView, cameraPos, cullFrustum));
        }
        DebugLines.draw(client.debug(), client.registry(), cameraPos);
    }

    /** Once the whole level is drawn: draws the lights over a shader pack's finished picture, while one is in use. */
    public static void afterLevel(LuminelClient client, Matrix4fc modelView, Vec3 cameraPos, Frustum cullFrustum) {
        if (client.shaderPackInUse()) {
            client.drawFrame(frame(modelView, cameraPos, cullFrustum));
        }
    }

    private static Frame frame(Matrix4fc modelView, Vec3 cameraPos, Frustum cullFrustum) {
        return new Frame(modelView, cameraPos, Minecraft.getInstance().getMainRenderTarget(), cullFrustum);
    }
}

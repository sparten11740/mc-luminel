package dev.luminel;

import dev.luminel.backend.Frame;
import dev.luminel.render.DebugLines;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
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

    /** Before the terrain is drawn: hands the frame to a backend drawing inside a shader pack. */
    public static void beforeLevel(LuminelClient client, Matrix4fc modelView, Vec3 cameraPos, Frustum cullFrustum) {
        client.beforeLevel(frame(modelView, cameraPos, cullFrustum));
    }

    /**
     * Once the opaque world, block entities included, is drawn: draws the debug overlay's lines, and the lights unless
     * a shader pack, whose passes would paint over them, is in use.
     */
    public static void atOpaque(LuminelClient client, Matrix4fc modelView, Vec3 cameraPos, Frustum cullFrustum) {
        if (!client.shaderPackInUse()) {
            drawHeldBack(client);
            client.drawFrame(frame(modelView, cameraPos, cullFrustum));
        }
        DebugLines.draw(client.debug(), client.registry(), cameraPos);
    }

    /**
     * Once the block entities are drawn and before the game buffers the block outline: draws those drawn last, in a
     * render type the game keeps no buffer for, which it holds back past {@link #atOpaque}, so the lights fall on them.
     */
    public static void afterBlockEntities(LuminelClient client) {
        if (client.mayDraw() && !client.shaderPackInUse()) {
            Minecraft.getInstance().renderBuffers().bufferSource().endLastBatch();
        }
    }

    /**
     * Draws the items in the level (in frames, dropped, held, on display) and banners' and shields' patterns, which the
     * game holds back past this moment, so the lights fall on them as on the rest of the opaque world.
     */
    private static void drawHeldBack(LuminelClient client) {
        if (client.mayDraw()) {
            MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
            buffers.endBatch(Sheets.translucentCullBlockSheet());
            buffers.endBatch(Sheets.bannerSheet());
            buffers.endBatch(Sheets.shieldSheet());
        }
    }

    /**
     * Once the whole level is drawn: draws the lights over a shader pack's finished picture, while one is in use, and
     * the overlay quads that wait for the level.
     */
    public static void afterLevel(LuminelClient client, Matrix4fc modelView, Vec3 cameraPos, Frustum cullFrustum) {
        if (client.shaderPackInUse()) {
            client.drawFrame(frame(modelView, cameraPos, cullFrustum));
        }
        client.afterLevel();
    }

    private static Frame frame(Matrix4fc modelView, Vec3 cameraPos, Frustum cullFrustum) {
        return new Frame(modelView, cameraPos, Minecraft.getInstance().getMainRenderTarget(), cullFrustum);
    }
}

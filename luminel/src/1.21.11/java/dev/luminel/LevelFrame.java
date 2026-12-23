package dev.luminel;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.luminel.backend.Frame;
import dev.luminel.render.DebugLines;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
//? if <26.1 {
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
//?}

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
        Frame frame = frame(modelView, cameraPos, cullFrustum);
        //? if >=26.3
        /*SolidPass.frame(client, frame);*/
        client.beforeLevel(frame);
        DebugLines.draw(client.debug(), client.registry());
    }

    /**
     * Once the opaque world and the entities are drawn: draws the lights unless a shader pack, whose passes would paint
     * over them, is in use. On 26.3 the wiring hands over the main render pass's end, and the frame is drawn here only
     * if {@link SolidPass} did not draw it before the pass's translucent terrain.
     */
    public static void atOpaque(LuminelClient client, Matrix4fc modelView, Vec3 cameraPos, Frustum cullFrustum) {
        //? if >=26.3 {
        /*if (SolidPass.took()) {
            return;
        }
        *///?}
        if (!client.shaderPackInUse()) {
            //? if <26.1
            drawHeldBack(client);
            client.drawFrame(frame(modelView, cameraPos, cullFrustum));
        }
    }

    //? if <26.1 {
    /**
     * Draws the items in the level (in frames, dropped, held, on display) and shields' patterns, which 1.21.11 holds
     * back past this moment, so the lights fall on them as on the rest of the opaque world.
     */
    private static void drawHeldBack(LuminelClient client) {
        if (client.mayDraw()) {
            MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
            buffers.endBatch(Sheets.translucentItemSheet());
            buffers.endBatch(Sheets.shieldSheet());
        }
    }
    //?}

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
        Minecraft minecraft = Minecraft.getInstance();
        //? if <26.2 {
        RenderTarget target = minecraft.getMainRenderTarget();
        //?} else
        /*RenderTarget target = minecraft.gameRenderer.mainRenderTarget();*/
        return new Frame(modelView, cameraPos, target, cullFrustum);
    }
}

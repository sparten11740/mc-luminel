package dev.luminel.platform.fabric;

import dev.luminel.LuminelClient;
import dev.luminel.render.LevelFrame;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * The library's wiring into Fabric's render events on 26.3, as NeoForgeRendering's is into NeoForge's: the view, the
 * camera and the frustum the game culls the level by are kept as the level's render state is extracted, and the
 * lights are drawn once the game's one main render pass has closed, from the event fired as it ends; no other pass
 * may open inside it, and its depth cannot be read while it draws, so they go on over translucent terrain too, and
 * under clouds and weather, drawn later. Under an Iris shader pack, where the player's settings draw them at all, they
 * are drawn once the whole level is, over the pack's finished picture instead, through
 * {@code mixin.GameRendererMixin}, as Fabric has no event there. A backend drawing inside a shader pack is handed the
 * frame as the level's render state is extracted, before the level is drawn, as the pack reads the lights while it
 * draws the level.
 */
public final class FabricRendering {
    /** The wiring the mixin reaches, once the client has started. */
    private static FabricRendering wired;

    private final LuminelClient client;
    /** The level's view matrix this frame, taking positions relative to the camera into view space. */
    private final Matrix4f modelView = new Matrix4f();
    private Vec3 cameraPos = Vec3.ZERO;
    /** The frustum the game culled the level by this frame, or null before the first. */
    private Frustum cullFrustum;

    private FabricRendering(LuminelClient client) {
        this.client = client;
    }

    /** Wires the client's drawing to the game's render events, where this version draws. */
    public static void wire(LuminelClient client) {
        FabricRendering rendering = new FabricRendering(client);
        LevelExtractionEvents.END_EXTRACTION.register(rendering::keepView);
        LevelRenderEvents.END_MAIN.register(rendering::drawAtEndOfMainPass);
        wired = rendering;
    }

    /** Draws over the finished level when a shader pack is in use; called by the mixin once the level is drawn. */
    public static void afterLevel() {
        if (wired != null && wired.client.shaderPackInUse()) {
            wired.drawLights();
        }
    }

    private void keepView(LevelExtractionContext context) {
        CameraRenderState camera = context.levelState().cameraRenderState;
        modelView.set(camera.viewRotationMatrix);
        cameraPos = camera.pos;
        cullFrustum = camera.cullFrustum;
        LevelFrame.beforeLevel(client, modelView, cameraPos, cullFrustum);
    }

    private void drawAtEndOfMainPass(LevelRenderContext context) {
        if (!client.shaderPackInUse()) {
            drawLights();
        }
    }

    private void drawLights() {
        LevelFrame.draw(client, modelView, cameraPos, cullFrustum);
    }
}

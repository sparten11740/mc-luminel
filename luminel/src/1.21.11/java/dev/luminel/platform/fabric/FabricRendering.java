package dev.luminel.platform.fabric;

import dev.luminel.LuminelClient;
import dev.luminel.render.LevelFrame;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
//? if <26.1 {
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
//?}
//? if >=26.1 {
/*import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.state.level.CameraRenderState;
*///?}
//? if >=26.2 {
/*import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
*///?}

/**
 * The library's wiring into Fabric's render events, as NeoForgeRendering's is into NeoForge's: the view, the camera
 * and the frustum the game culls the level by are kept as the level's render state is extracted, and the lights are
 * drawn once the opaque terrain and the entities are on the main target (before translucent terrain on 1.21.11, after
 * the solid features from 26.1), so entities are lit and water draws over a lit floor; on 26.3 once the game's one
 * main render pass has closed, as no other pass may open inside it and its depth cannot be read while it draws, so
 * over translucent terrain too. Under an Iris shader pack, where
 * the player's settings draw them at all, they are drawn once the whole level is, over the pack's finished picture
 * instead, through {@code mixin.GameRendererMixin}, as Fabric has no event there. A backend drawing inside a shader
 * pack is handed the frame as the level's render state is extracted, before the level is drawn, as the pack reads the
 * lights while it draws the level.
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
        //? if <26.1 {
        WorldRenderEvents.END_EXTRACTION.register(rendering::keepView);
        WorldRenderEvents.BEFORE_TRANSLUCENT.register(context -> rendering.drawOntoLevel());
        //?}
        //? if >=26.1 && <26.2 {
        /*LevelRenderEvents.END_EXTRACTION.register(rendering::keepView);
        *///?}
        //? if >=26.2 {
        /*LevelExtractionEvents.END_EXTRACTION.register(rendering::keepView);
        *///?}
        //? if >=26.1 && <26.3 {
        /*LevelRenderEvents.AFTER_SOLID_FEATURES.register(context -> rendering.drawOntoLevel());
        *///?}
        //? if >=26.3 {
        /*LevelRenderEvents.END_MAIN.register(context -> rendering.drawOntoLevel());
        *///?}
        wired = rendering;
    }

    /** Draws over the finished level when a shader pack is in use; called by the mixin once the level is drawn. */
    public static void afterLevel() {
        if (wired != null && wired.client.shaderPackInUse()) {
            wired.drawLights();
        }
    }
    //? if <26.1 {

    private void keepView(WorldExtractionContext context) {
        modelView.set(context.viewMatrix());
        cameraPos = context.camera().position();
        cullFrustum = context.frustum();
        LevelFrame.beforeLevel(client, modelView, cameraPos, cullFrustum);
    }
    //?}
    //? if >=26.1 {
    /*

    private void keepView(LevelExtractionContext context) {
        CameraRenderState camera = context.levelState().cameraRenderState;
        modelView.set(camera.viewRotationMatrix);
        cameraPos = camera.pos;
        cullFrustum = camera.cullFrustum;
        LevelFrame.beforeLevel(client, modelView, cameraPos, cullFrustum);
    }
    *///?}

    private void drawOntoLevel() {
        if (!client.shaderPackInUse()) {
            drawLights();
        }
    }

    private void drawLights() {
        LevelFrame.draw(client, modelView, cameraPos, cullFrustum);
    }
}

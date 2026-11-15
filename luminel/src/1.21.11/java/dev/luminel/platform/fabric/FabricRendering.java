package dev.luminel.platform.fabric;

import dev.luminel.LuminelClient;
//? if <26.3 {
import dev.luminel.render.LevelFrame;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
//?}
//? if <26.1 {
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
//?}
//? if >=26.1 && <26.3 {
/*import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.state.level.CameraRenderState;
*///?}
//? if >=26.2 && <26.3 {
/*import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
*///?}

/**
 * The library's wiring into Fabric's render events, as NeoForgeRendering's is into NeoForge's: the view and the
 * camera are kept as the level's render state is extracted, and the lights are drawn once the opaque terrain and the
 * entities are on the main target (before translucent terrain on 1.21.11, after the solid features from 26.1), so
 * entities are lit and water draws over a lit floor. Under an Iris shader pack they are drawn once the whole level is,
 * over the pack's finished picture instead, through {@code mixin.GameRendererMixin}, as Fabric has no event there.
 * 26.3's renderer is not here yet, so there nothing is wired and the lights are not drawn.
 */
public final class FabricRendering {
    //? if <26.3 {
    /** The wiring the mixin reaches, once the client has started. */
    private static FabricRendering wired;

    private final LuminelClient client;
    /** The level's view matrix this frame, taking positions relative to the camera into view space. */
    private final Matrix4f modelView = new Matrix4f();
    private Vec3 cameraPos = Vec3.ZERO;

    private FabricRendering(LuminelClient client) {
        this.client = client;
    }
    //?}

    /** Wires the client's drawing to the game's render events, where this version draws. */
    public static void wire(LuminelClient client) {
        //? if <26.3 {
        FabricRendering rendering = new FabricRendering(client);
        //?}
        //? if <26.1 {
        WorldRenderEvents.END_EXTRACTION.register(rendering::keepView);
        WorldRenderEvents.BEFORE_TRANSLUCENT.register(context -> rendering.drawAfterOpaqueFeatures());
        //?}
        //? if >=26.1 && <26.2 {
        /*LevelRenderEvents.END_EXTRACTION.register(rendering::keepView);
        *///?}
        //? if >=26.2 && <26.3 {
        /*LevelExtractionEvents.END_EXTRACTION.register(rendering::keepView);
        *///?}
        //? if >=26.1 && <26.3 {
        /*LevelRenderEvents.AFTER_SOLID_FEATURES.register(context -> rendering.drawAfterOpaqueFeatures());
        *///?}
        //? if <26.3 {
        wired = rendering;
        //?}
    }

    /** Draws over the finished level when a shader pack is in use; called by the mixin once the level is drawn. */
    public static void afterLevel() {
        //? if <26.3 {
        if (wired != null && wired.client.shaderPackInUse()) {
            wired.drawLights();
        }
        //?}
    }
    //? if <26.1 {

    private void keepView(WorldExtractionContext context) {
        modelView.set(context.viewMatrix());
        cameraPos = context.camera().position();
        client.noteShaderPack();
    }
    //?}
    //? if >=26.1 && <26.3 {
    /*

    private void keepView(LevelExtractionContext context) {
        CameraRenderState camera = context.levelState().cameraRenderState;
        modelView.set(camera.viewRotationMatrix);
        cameraPos = camera.pos;
        client.noteShaderPack();
    }
    *///?}
    //? if <26.3 {

    private void drawAfterOpaqueFeatures() {
        if (!client.shaderPackInUse()) {
            drawLights();
        }
    }

    private void drawLights() {
        LevelFrame.draw(client, modelView, cameraPos);
    }
    //?}
}

package dev.luminel.platform.fabric;

import dev.luminel.LuminelClient;
//? if <26.1 {
import dev.luminel.backend.Frame;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
//?}

/**
 * The library's wiring into Fabric's render events, as NeoForgeRendering's is into NeoForge's: the view and the
 * camera are kept as the level's render state is extracted, and the lights are drawn once the opaque terrain and the
 * entities are on the main target, before translucent terrain, so entities are lit and water draws over a lit floor.
 * Under an Iris shader pack they are drawn once the whole level is, over the pack's finished picture instead, through
 * {@code mixin.GameRendererMixin}, as Fabric has no event there. On 26.x the renderer is not ported yet, so nothing is
 * wired and the lights are not drawn.
 */
public final class FabricRendering {
    //? if <26.1 {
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
        //? if <26.1 {
        FabricRendering rendering = new FabricRendering(client);
        WorldRenderEvents.END_EXTRACTION.register(rendering::keepView);
        WorldRenderEvents.BEFORE_TRANSLUCENT.register(rendering::drawBeforeTranslucent);
        wired = rendering;
        //?}
    }

    /** Draws over the finished level when a shader pack is in use; called by the mixin once the level is drawn. */
    public static void afterLevel() {
        //? if <26.1 {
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

    private void drawBeforeTranslucent(WorldRenderContext context) {
        if (!client.shaderPackInUse()) {
            drawLights();
        }
    }

    private void drawLights() {
        Minecraft minecraft = Minecraft.getInstance();
        client.drawFrame(new Frame(modelView, cameraPos, minecraft.getMainRenderTarget()),
            minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false));
    }
    //?}
}

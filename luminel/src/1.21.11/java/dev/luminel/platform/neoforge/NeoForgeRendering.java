package dev.luminel.platform.neoforge;

import dev.luminel.LuminelClient;
import net.neoforged.bus.api.IEventBus;
//? if <26.1 {
import dev.luminel.backend.Frame;
import dev.luminel.render.LightPipelines;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
//?}

/**
 * The library's wiring into NeoForge's render events: its pipelines are registered as the game gathers them, and the
 * lights are drawn once the opaque terrain and the entities are on the main target, from the stage event fired there,
 * so entities are lit and translucent terrain draws over a lit floor. Under an Iris shader pack they are drawn once
 * the whole level is, over the pack's finished picture instead, since the pack's own passes paint over anything put on
 * the main target sooner. On 26.x the renderer is not ported yet, so nothing is wired and the lights are not drawn.
 */
public final class NeoForgeRendering {
    //? if <26.1 {
    private final LuminelClient client;

    private NeoForgeRendering(LuminelClient client) {
        this.client = client;
    }
    //?}

    /** Wires the client's drawing to the game's render events, where this version draws. */
    public static void wire(IEventBus modBus, LuminelClient client) {
        //? if <26.1 {
        NeoForgeRendering rendering = new NeoForgeRendering(client);
        modBus.addListener(rendering::registerPipelines);
        NeoForge.EVENT_BUS.addListener(rendering::drawAfterEntities);
        NeoForge.EVENT_BUS.addListener(rendering::drawAfterLevel);
        //?}
    }
    //? if <26.1 {

    private void registerPipelines(RegisterRenderPipelinesEvent event) {
        LightPipelines.all().forEach(event::registerPipeline);
    }

    private void drawAfterEntities(RenderLevelStageEvent.AfterEntities event) {
        if (!client.noteShaderPack()) {
            drawLights(event);
        }
    }

    private void drawAfterLevel(RenderLevelStageEvent.AfterLevel event) {
        if (client.shaderPackInUse()) {
            drawLights(event);
        }
    }

    private void drawLights(RenderLevelStageEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        client.drawFrame(new Frame(event.getModelViewMatrix(), event.getLevelRenderState().cameraRenderState.pos,
            minecraft.getMainRenderTarget()), minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false));
    }
    //?}
}

package dev.luminel.platform.neoforge;

import dev.luminel.LuminelClient;
import net.neoforged.bus.api.IEventBus;
//? if <26.3 {
import dev.luminel.render.LevelFrame;
import dev.luminel.render.LightPipelines;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
//?}

/**
 * The library's wiring into NeoForge's render events: its pipelines are registered as the game gathers them, and the
 * lights are drawn once the opaque terrain and the entities are on the main target, from the stage event fired there
 * (AfterEntities on 1.21.11, AfterOpaqueFeatures from 26.1), so entities are lit and translucent terrain draws over a
 * lit floor. Under an Iris shader pack they are drawn once the whole level is, over the pack's finished picture
 * instead, since the pack's own passes paint over anything put on the main target sooner. 26.3's renderer is not here
 * yet, so there nothing is wired and the lights are not drawn.
 */
public final class NeoForgeRendering {
    //? if <26.3 {
    private final LuminelClient client;

    private NeoForgeRendering(LuminelClient client) {
        this.client = client;
    }
    //?}

    /** Wires the client's drawing to the game's render events, where this version draws. */
    public static void wire(IEventBus modBus, LuminelClient client) {
        //? if <26.3 {
        NeoForgeRendering rendering = new NeoForgeRendering(client);
        modBus.addListener(rendering::registerPipelines);
        NeoForge.EVENT_BUS.addListener(rendering::drawAfterOpaqueFeatures);
        NeoForge.EVENT_BUS.addListener(rendering::drawAfterLevel);
        //?}
    }
    //? if <26.3 {

    private void registerPipelines(RegisterRenderPipelinesEvent event) {
        LightPipelines.all().forEach(event::registerPipeline);
    }

    //? if <26.1 {
    private void drawAfterOpaqueFeatures(RenderLevelStageEvent.AfterEntities event) {
    //?} else
    /*private void drawAfterOpaqueFeatures(RenderLevelStageEvent.AfterOpaqueFeatures event) {*/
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
        LevelFrame.draw(client, event.getModelViewMatrix(), event.getLevelRenderState().cameraRenderState.pos);
    }
    //?}
}

package dev.luminel.platform.neoforge;

import dev.luminel.LuminelClient;
import dev.luminel.render.LevelFrame;
import dev.luminel.render.LightPipelines;
import net.minecraft.client.renderer.culling.Frustum;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The library's wiring into NeoForge's render events: its pipelines are registered as the game gathers them, and the
 * lights are drawn once the opaque terrain and the entities are on the main target, from the stage event fired there
 * (AfterEntities on 1.21.11, AfterOpaqueFeatures from 26.1), so entities are lit and translucent terrain draws over a
 * lit floor. Under an Iris shader pack, where the player's settings draw them at all, they are drawn once the whole
 * level is, over the pack's finished picture instead, since the pack's own passes paint over anything put on the main
 * target sooner. The frustum the game culls
 * the level by is kept as the level's render state is extracted, so the lights in sight are ranked first.
 */
public final class NeoForgeRendering {
    private final LuminelClient client;
    /** The frustum the game culled the level by this frame, or null before the first. */
    private Frustum cullFrustum;

    private NeoForgeRendering(LuminelClient client) {
        this.client = client;
    }

    /** Wires the client's drawing to the game's render events, where this version draws. */
    public static void wire(IEventBus modBus, LuminelClient client) {
        NeoForgeRendering rendering = new NeoForgeRendering(client);
        modBus.addListener(rendering::registerPipelines);
        NeoForge.EVENT_BUS.addListener(rendering::keepFrustum);
        NeoForge.EVENT_BUS.addListener(rendering::drawAfterOpaqueFeatures);
        NeoForge.EVENT_BUS.addListener(rendering::drawAfterLevel);
    }

    private void registerPipelines(RegisterRenderPipelinesEvent event) {
        LightPipelines.all().forEach(event::registerPipeline);
    }

    private void keepFrustum(ExtractLevelRenderStateEvent event) {
        cullFrustum = event.getFrustum();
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
        LevelFrame.draw(client, event.getModelViewMatrix(), event.getLevelRenderState().cameraRenderState.pos,
            cullFrustum);
    }
}

package dev.lightspike.platform.neoforge;

import dev.lightspike.LightspikeClient;
import dev.lightspike.backend.Frame;
import dev.lightspike.client.LightspikeCommand;
import dev.lightspike.render.LightPipelines;
import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.FrameGraphSetupEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;

/**
 * The library's wiring into NeoForge's client events: its pipelines are registered as the game gathers them, the
 * level's projection is kept from the frame graph's set-up, and the lights are drawn once the opaque terrain is on the
 * main target, from the stage event fired there. Under an Iris shader pack they are drawn once the whole level is,
 * over the pack's finished picture instead, since the pack's own passes paint over anything put on the main target
 * sooner.
 */
public final class NeoForgeClientPlatform {
    private final LightspikeClient client;
    /** The level's projection this frame, from the frame graph's set-up: the stage events do not carry it. */
    private final Matrix4f projection = new Matrix4f();

    public NeoForgeClientPlatform(IEventBus modBus, LightspikeClient client) {
        this.client = client;
        modBus.addListener(this::registerPipelines);
        NeoForge.EVENT_BUS.addListener(this::keepProjection);
        NeoForge.EVENT_BUS.addListener(this::drawAfterOpaqueBlocks);
        NeoForge.EVENT_BUS.addListener(this::drawAfterLevel);
        NeoForge.EVENT_BUS.addListener(this::registerCommands);
    }

    private void registerPipelines(RegisterRenderPipelinesEvent event) {
        LightPipelines.all().forEach(event::registerPipeline);
    }

    private void keepProjection(FrameGraphSetupEvent event) {
        projection.set(event.getProjectionMatrix());
    }

    private void drawAfterOpaqueBlocks(RenderLevelStageEvent.AfterOpaqueBlocks event) {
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
        client.registry().beginFrame();
        client.registry().draw(new Frame(event.getModelViewMatrix(), projection,
            event.getLevelRenderState().cameraRenderState.pos, Minecraft.getInstance().getMainRenderTarget()));
    }

    private void registerCommands(RegisterClientCommandsEvent event) {
        LightspikeCommand.register(event.getDispatcher(), client);
    }
}

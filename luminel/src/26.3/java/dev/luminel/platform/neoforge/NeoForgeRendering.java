package dev.luminel.platform.neoforge;

import dev.luminel.Luminel;
import dev.luminel.LuminelClient;
import dev.luminel.client.DebugReport;
import dev.luminel.render.LevelFrame;
import dev.luminel.render.LightPipelines;
import net.minecraft.client.gui.components.debug.DebugScreenEntryStatus;
import net.minecraft.client.gui.components.debug.DebugScreenProfile;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.RegisterDebugEntriesEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The library's wiring into NeoForge's render events on 26.3: its pipelines are registered as the game gathers them,
 * and the lights are drawn once the whole level is, from the stage event fired there. Every earlier stage hands its
 * handlers the game's one main render pass, from the opaque terrain to the translucent, which no other pass may open
 * inside of and whose depth cannot be read while it draws; so this is the first moment the lights can go on, over
 * translucents, particles, clouds and weather too. It is also where they go under an Iris shader pack, over the pack's
 * finished picture, where the player's settings draw them there at all, so here the pack is only noted. The frustum
 * the game culled the level by comes with the level's render state, so the lights in sight are ranked first. A backend
 * drawing inside a shader pack is handed the frame as that state is extracted, before the level is drawn, as the pack
 * reads the lights while it draws the level.
 */
public final class NeoForgeRendering {
    /** Luminel's entry on the debug screen, shown there unless the player turns it off. */
    private static final Identifier DEBUG_ENTRY = Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "lights");

    private final LuminelClient client;

    private NeoForgeRendering(LuminelClient client) {
        this.client = client;
    }

    /** Wires the client's drawing to the game's render events, where this version draws. */
    public static void wire(IEventBus modBus, LuminelClient client) {
        NeoForgeRendering rendering = new NeoForgeRendering(client);
        modBus.addListener(rendering::registerPipelines);
        modBus.addListener(rendering::registerDebugEntry);
        NeoForge.EVENT_BUS.addListener(rendering::beforeLevel);
        NeoForge.EVENT_BUS.addListener(rendering::drawAfterLevel);
    }

    private void registerPipelines(RegisterRenderPipelinesEvent event) {
        LightPipelines.all().forEach(event::registerPipeline);
    }

    /** Adds Luminel's line to the debug screen: the backend, the lights drawn of those placed, the pass's time. */
    private void registerDebugEntry(RegisterDebugEntriesEvent event) {
        event.register(DEBUG_ENTRY, (displayer, level, clientChunk, serverChunk) ->
            displayer.addToGroup(DEBUG_ENTRY, DebugReport.debugScreenLine(client)));
        event.includeInProfile(DEBUG_ENTRY, DebugScreenProfile.DEFAULT, DebugScreenEntryStatus.IN_OVERLAY);
    }

    /**
     * Hands the client the frame as the level's render state is extracted, before the level is drawn, for a backend
     * drawing inside a shader pack, which reads the lights while it draws the level.
     */
    private void beforeLevel(ExtractLevelRenderStateEvent event) {
        CameraRenderState camera = event.getRenderState().cameraRenderState;
        LevelFrame.beforeLevel(client, camera.viewRotationMatrix, camera.pos, camera.cullFrustum);
    }

    private void drawAfterLevel(RenderLevelStageEvent.AfterLevel event) {
        client.noteShaderPack();
        CameraRenderState camera = event.getLevelRenderState().cameraRenderState;
        LevelFrame.draw(client, event.getModelViewMatrix(), camera.pos, camera.cullFrustum);
    }
}

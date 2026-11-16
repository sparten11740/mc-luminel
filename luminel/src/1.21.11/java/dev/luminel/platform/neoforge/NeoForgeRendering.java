package dev.luminel.platform.neoforge;

import dev.luminel.Luminel;
import dev.luminel.LuminelClient;
import dev.luminel.client.DebugReport;
import dev.luminel.render.LevelFrame;
import dev.luminel.render.LightPipelines;
import net.minecraft.client.gui.components.debug.DebugScreenEntryStatus;
import net.minecraft.client.gui.components.debug.DebugScreenProfile;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.RegisterDebugEntriesEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
//? if <26.1 {
import net.minecraft.client.renderer.state.CameraRenderState;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
//?} else {
/*import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4fc;
*///?}

/**
 * The library's wiring into NeoForge's render events: its pipelines are registered as the game gathers them, and the
 * lights are drawn once the opaque terrain and the entities are on the main target, from the stage event fired there
 * (AfterEntities on 1.21.11, AfterOpaqueFeatures from 26.1), so entities are lit and translucent terrain draws over a
 * lit floor; on 26.3 once the whole level is, as every earlier stage lies inside the game's one main render pass, which
 * no other pass may open inside of and whose depth cannot be read while it draws. Under an Iris shader pack, where the
 * player's settings draw them at all, they are drawn once the whole level is, over the pack's finished picture
 * instead, since the pack's own passes paint over anything put on the main target sooner. The frustum the game culls
 * the level by is kept as the level's render state is extracted, so the lights in sight are ranked first, and there,
 * before the level is drawn, a backend drawing inside a shader pack is handed the frame, as the pack reads the lights
 * while it draws the level.
 */
public final class NeoForgeRendering {
    /** Luminel's entry on the debug screen, shown there unless the player turns it off. */
    private static final Identifier DEBUG_ENTRY = Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "lights");

    private final LuminelClient client;
    /** The frustum the game culled the level by this frame, or null before the first. */
    private Frustum cullFrustum;
    //? if <26.1 {
    /** The level's view this frame, the camera's rotation, made once and set each frame. */
    private final Matrix4f view = new Matrix4f();
    private final Quaternionf rotation = new Quaternionf();
    //?}

    private NeoForgeRendering(LuminelClient client) {
        this.client = client;
    }

    /** Wires the client's drawing to the game's render events, where this version draws. */
    public static void wire(IEventBus modBus, LuminelClient client) {
        NeoForgeRendering rendering = new NeoForgeRendering(client);
        modBus.addListener(rendering::registerPipelines);
        modBus.addListener(rendering::registerDebugEntry);
        NeoForge.EVENT_BUS.addListener(rendering::keepFrustum);
        //? if <26.3
        NeoForge.EVENT_BUS.addListener(rendering::drawAfterOpaqueFeatures);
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
     * Keeps the frustum the level is culled by, and hands the client the frame before the level is drawn, for a backend
     * drawing inside a shader pack: the view is the camera's rotation, as the game draws the level through it.
     */
    private void keepFrustum(ExtractLevelRenderStateEvent event) {
        CameraRenderState camera = event.getRenderState().cameraRenderState;
        //? if <26.3 {
        cullFrustum = event.getFrustum();
        //?} else
        /*cullFrustum = camera.cullFrustum;*/
        //? if <26.1 {
        view.rotation(event.getCamera().rotation().conjugate(rotation));
        //?} else
        /*Matrix4fc view = camera.viewRotationMatrix;*/
        LevelFrame.beforeLevel(client, view, camera.pos, cullFrustum);
    }

    //? if <26.1 {
    private void drawAfterOpaqueFeatures(RenderLevelStageEvent.AfterEntities event) {
    //?} else
    /*private void drawAfterOpaqueFeatures(RenderLevelStageEvent.AfterOpaqueFeatures event) {*/
        if (!client.shaderPackInUse()) {
            drawLights(event);
        }
    }

    /** Draws over a shader pack's finished picture; on 26.3 always, the first moment its lights can go on. */
    private void drawAfterLevel(RenderLevelStageEvent.AfterLevel event) {
        //? if <26.3 {
        if (client.shaderPackInUse()) {
            drawLights(event);
        }
        //?} else
        /*drawLights(event);*/
    }

    private void drawLights(RenderLevelStageEvent event) {
        LevelFrame.draw(client, event.getModelViewMatrix(), event.getLevelRenderState().cameraRenderState.pos,
            cullFrustum);
    }
}

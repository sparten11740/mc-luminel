package dev.luminel.platform.neoforge;

import dev.luminel.LevelFrame;
import dev.luminel.Luminel;
import dev.luminel.LuminelClient;
import dev.luminel.client.DebugReport;
import dev.luminel.render.LightPipelines;
import java.util.List;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.client.gui.components.debug.DebugScreenEntryStatus;
import net.minecraft.client.gui.components.debug.DebugScreenProfile;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
//? if <26.4
import net.neoforged.neoforge.client.event.RegisterDebugEntriesEvent;
//? if <26.4
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
//? if <26.3 {
import dev.luminel.render.PipelineWarmUp;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
//?}
//? if <26.1 {
import net.minecraft.client.renderer.state.CameraRenderState;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
//?} else {
/*import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4fc;
*///?}

/**
 * The wiring into NeoForge's render events: registers the pipelines as the game gathers them and hands
 * {@link LevelFrame} its moments: as the level's render state is extracted; once the opaque terrain and all entities
 * are drawn (from 26.1 those drawn blended, as players' skins, come last), so entities are lit and translucent terrain
 * draws over a lit floor (on 26.3 after the level, as every earlier stage lies inside the main render pass, for a frame
 * its mixin's moments there left undrawn); once the translucent terrain is drawn, before 26.3; and once the whole level
 * is drawn.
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
        //? if <26.4
        modBus.addListener(rendering::registerPipelines);
        //? if <26.3
        modBus.addListener(NeoForgeRendering::warmUpPipelines);
        //? if >=26.4 {
        /*DebugEntry.register(modBus, DEBUG_ENTRY, client);
        *///?} else
        modBus.addListener(rendering::registerDebugEntry);
        NeoForge.EVENT_BUS.addListener(rendering::keepFrustum);
        //? if <26.1
        NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.AfterEntities.class, rendering::atOpaque);
        //? if >=26.1 && <26.3
        /*NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.AfterTranslucentFeatures.class, rendering::atOpaque);*/
        //? if >=26.3
        /*NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.AfterLevel.class, rendering::atOpaque);*/
        //? if <26.3 {
        NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.AfterTranslucentBlocks.class,
            event -> client.afterTranslucents());
        //?}
        NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.AfterLevel.class, rendering::afterLevel);
    }

    //? if <26.4 {
    private void registerPipelines(RegisterRenderPipelinesEvent event) {
        //? if <26.3 {
        LightPipelines.all().forEach(event::registerPipeline);
        //?} else
        /*LightPipelines.all().forEach(event::registerOptionalPipeline);*/
    }

    //? if <26.3 {
    /** Has the pipelines compiled ahead as the game loads its resources, before it compiles them. */
    private static void warmUpPipelines(AddClientReloadListenersEvent event) {
        event.addListener(PipelineWarmUp.ID, new PipelineWarmUp());
    }
    //?}

    /** Adds Luminel's line to the debug screen. */
    private void registerDebugEntry(RegisterDebugEntriesEvent event) {
        event.register(DEBUG_ENTRY, (displayer, level, clientChunk, serverChunk) -> addDebugLine(displayer));
        event.includeInProfile(DEBUG_ENTRY, DebugScreenProfile.DEFAULT, DebugScreenEntryStatus.IN_OVERLAY);
    }

    /** Shows Luminel's line in its entry, cut short to fit either column, unless the player's settings hide it. */
    private void addDebugLine(DebugScreenDisplayer displayer) {
        List<String> lines = DebugReport.debugScreenLines(client);
        if (lines != null) {
            displayer.addToGroup(DEBUG_ENTRY, lines);
        }
    }

    //?}

    /** Keeps the frustum and hands over the moment before the level is drawn, seen through the camera's rotation. */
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

    private void atOpaque(RenderLevelStageEvent event) {
        LevelFrame.atOpaque(client, event.getModelViewMatrix(), event.getLevelRenderState().cameraRenderState.pos,
            cullFrustum);
    }

    private void afterLevel(RenderLevelStageEvent event) {
        LevelFrame.afterLevel(client, event.getModelViewMatrix(), event.getLevelRenderState().cameraRenderState.pos,
            cullFrustum);
    }
}

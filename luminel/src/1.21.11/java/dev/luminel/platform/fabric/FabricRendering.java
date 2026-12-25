package dev.luminel.platform.fabric;

import dev.luminel.LevelFrame;
import dev.luminel.LuminelClient;
import dev.luminel.render.LightPipelines;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
//? if <26.3 {
import dev.luminel.render.PipelineWarmUp;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.server.packs.PackType;
//?}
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
//? if >=26.4 {
/*import dev.luminel.Luminel;
import dev.luminel.SolidPass;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.resources.Identifier;
*///?}

/**
 * The wiring into Fabric's render events, handing {@link LevelFrame} its moments: as the level's render state is
 * extracted, where the view, camera and frustum are kept; once the opaque terrain and all entities are drawn (from
 * 26.1 those drawn blended, as players' skins, come last), so entities are lit and water draws over a lit floor (from
 * 26.3 the mixin draws there, with a fallback after the main render pass closes); once the translucent terrain is
 * drawn, before 26.3 (1.21.11's only such moment being the end of its main pass); and once the whole level is drawn,
 * through the mixin {@code GameRendererMixin}.
 */
public final class FabricRendering {
    //? if >=26.4 {
    /*/^* The phase of the main pass's end after every mod's own draws. ^/
    private static final Identifier AFTER_MODS = Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "after_mods");
    *///?}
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
        // Have the game link every pipeline as its shaders load, even without a parallel driver warm-up.
        //? if <26.3 {
        LightPipelines.all().forEach(RenderPipelines::register);
        //?} else if <26.4
        /*LightPipelines.all().forEach(RenderPipelines::registerOptional);*/
        //? if <26.1 {
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloader(PipelineWarmUp.ID, new PipelineWarmUp());
        //?}
        //? if >=26.1 && <26.3 {
        /*ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(PipelineWarmUp.ID, new PipelineWarmUp());
        *///?}
        //? if <26.1 {
        WorldRenderEvents.END_EXTRACTION.register(rendering::keepView);
        WorldRenderEvents.BEFORE_TRANSLUCENT.register(context -> rendering.atOpaque());
        WorldRenderEvents.END_MAIN.register(context -> client.afterTranslucents());
        //?}
        //? if >=26.1 && <26.2 {
        /*LevelRenderEvents.END_EXTRACTION.register(rendering::keepView);
        *///?}
        //? if >=26.2 {
        /*LevelExtractionEvents.END_EXTRACTION.register(rendering::keepView);
        *///?}
        //? if >=26.1 && <26.3 {
        /*// 26.1 runs AFTER_TRANSLUCENT_FEATURES with those features still in their buffers.
        LevelRenderEvents.BEFORE_TRANSLUCENT_TERRAIN.register(context -> rendering.atOpaque());
        LevelRenderEvents.AFTER_TRANSLUCENT_TERRAIN.register(context -> client.afterTranslucents());
        *///?} else if >=26.4 {
        /*rendering.wireAfterPass();*///?} else if >=26.3 {
        /*LevelRenderEvents.END_MAIN.register(context -> rendering.atOpaque());
        *///?}
        wired = rendering;
    }

    /** Hands over the moment the whole level is drawn; called by the mixin. */
    public static void afterLevel() {
        if (wired != null) {
            LevelFrame.afterLevel(wired.client, wired.modelView, wired.cameraPos, wired.cullFrustum);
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

    private void atOpaque() {
        LevelFrame.atOpaque(client, modelView, cameraPos, cullFrustum);
    }
    //? if >=26.4 {

    /*private void wireAfterPass() {
        // END_MAIN now runs with the pass open, the one opened in the game's place until all mods have drawn in it.
        LevelRenderEvents.END_MAIN.addPhaseOrdering(Event.DEFAULT_PHASE, AFTER_MODS);
        LevelRenderEvents.END_MAIN.register(AFTER_MODS, context -> SolidPass.afterTransparency());
        // With improved transparency, executeOit draws the lights next.
        LevelRenderEvents.AFTER_RENDER_PASS.register(context -> {
            if (!client.depthLights().shaderTransparency()) {
                atOpaque();
            }
        });
    }
    *///?}
}

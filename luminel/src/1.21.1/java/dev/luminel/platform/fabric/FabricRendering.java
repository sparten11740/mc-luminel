package dev.luminel.platform.fabric;

import dev.luminel.LuminelClient;
import dev.luminel.backend.Frame;
import dev.luminel.render.DebugLines;
import dev.luminel.render.LightShaders;
import dev.luminel.render.Shaping;
import java.io.IOException;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * The library's wiring into Fabric's render events on 1.21.1, as NeoForgeRendering's is into NeoForge's: the light
 * shaders are registered as the game loads its core shaders, the view and the camera are kept as the level starts to
 * draw (the renderer takes the projection from the game) and the frustum the game culls the level by once it is set
 * up, so the lights in sight are ranked first, and the lights are drawn once the opaque world, entities and block
 * entities included, is on the main target, just before the debug renderer and the translucent terrain. Under an Iris
 * shader pack they are drawn once the whole level is, over the pack's finished picture instead, through {@code
 * mixin.GameRendererMixin}, as Fabric has no event there, unless the pack draws them itself, handed them once the
 * frustum is set up, before the terrain is drawn.
 */
public final class FabricRendering {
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
        CoreShaderRegistrationCallback.EVENT.register(FabricRendering::registerShaders);
        WorldRenderEvents.START.register(rendering::keepView);
        WorldRenderEvents.AFTER_SETUP.register(rendering::keepFrustum);
        WorldRenderEvents.BEFORE_DEBUG_RENDER.register(rendering::drawAfterBlockEntities);
        wired = rendering;
    }

    /** Draws over the finished level when a shader pack is in use; called by the mixin once the level is drawn. */
    public static void afterLevel() {
        if (wired != null && wired.client.shaderPackInUse()) {
            wired.drawLights();
        }
    }

    private static void registerShaders(CoreShaderRegistrationCallback.RegistrationContext context)
        throws IOException {
        for (Map.Entry<Shaping, ResourceLocation> shader : LightShaders.locations().entrySet()) {
            Shaping shaping = shader.getKey();
            context.register(shader.getValue(), LightShaders.FORMAT, loaded -> LightShaders.loaded(shaping, loaded));
        }
        context.register(LightShaders.STAND_IN, LightShaders.FORMAT, LightShaders::standInLoaded);
    }

    private void keepView(WorldRenderContext context) {
        modelView.set(context.positionMatrix());
        cameraPos = context.camera().getPosition();
        client.noteShaderPack();
    }

    /**
     * Keeps the frustum the level is culled by once it is set up, and hands the client the frame there, before the
     * terrain is drawn, for a backend drawing inside a shader pack, which reads the lights while it draws the level.
     */
    private void keepFrustum(WorldRenderContext context) {
        cullFrustum = context.frustum();
        client.beforeLevel(frame(), partialTick());
    }

    /** Draws the lights after block entities without a shader pack, and the debug overlay's lines. */
    private void drawAfterBlockEntities(WorldRenderContext context) {
        if (!client.shaderPackInUse()) {
            drawLights();
        }
        DebugLines.draw(client, cameraPos);
    }

    private void drawLights() {
        client.drawFrame(frame(), partialTick());
    }

    /** The frame as kept this frame: the view, the camera and the frustum the game culled the level by. */
    private Frame frame() {
        return new Frame(modelView, cameraPos, Minecraft.getInstance().getMainRenderTarget(), cullFrustum);
    }

    private static float partialTick() {
        return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
    }
}

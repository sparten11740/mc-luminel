package dev.luminel.platform.fabric;

import dev.luminel.LevelFrame;
import dev.luminel.LuminelClient;
import dev.luminel.render.LightShaders;
import java.io.IOException;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * The library's wiring into Fabric's render events on 1.21.1, as NeoForgeRendering's is into NeoForge's: the light
 * shaders are registered as the game loads its core shaders, the view and the camera are kept as the level starts to
 * draw (the renderer takes the projection from the game) and the frustum the game culls the level by once it is set
 * up, and {@link LevelFrame} is handed the moments the lights may be drawn at: there, before the terrain is drawn; once
 * the opaque world, entities and block entities included, is on the main target, just before the debug renderer and
 * the translucent terrain; and once the whole level is drawn, through {@code mixin.GameRendererMixin}, as Fabric has
 * no event there.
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
        WorldRenderEvents.BEFORE_DEBUG_RENDER.register(context -> rendering.atOpaque());
        wired = rendering;
    }

    /** Hands over the moment the whole level is drawn; called by the mixin. */
    public static void afterLevel() {
        if (wired != null) {
            LevelFrame.afterLevel(wired.client, wired.modelView, wired.cameraPos, wired.cullFrustum);
        }
    }

    private static void registerShaders(CoreShaderRegistrationCallback.RegistrationContext context)
        throws IOException {
        context.register(LightShaders.LIGHTS, LightShaders.FORMAT, LightShaders::lightsLoaded);
        context.register(LightShaders.STAND_IN, LightShaders.FORMAT, LightShaders::standInLoaded);
    }

    private void keepView(WorldRenderContext context) {
        modelView.set(context.positionMatrix());
        cameraPos = context.camera().getPosition();
    }

    /** Keeps the frustum the level is culled by once it is set up, and hands over that moment, before the terrain. */
    private void keepFrustum(WorldRenderContext context) {
        cullFrustum = context.frustum();
        LevelFrame.beforeLevel(client, modelView, cameraPos, cullFrustum);
    }

    private void atOpaque() {
        LevelFrame.atOpaque(client, modelView, cameraPos, cullFrustum);
    }
}

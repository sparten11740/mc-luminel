package dev.luminel.platform.fabric;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.luminel.LevelFrame;
import dev.luminel.LuminelClient;
import dev.luminel.render.LightShaders;
import java.io.IOException;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * The wiring into Fabric's render events on 1.21.1: registers Luminel's shaders as the game loads its core shaders and
 * hands {@link LevelFrame} its moments: once the frustum is set up, before the terrain; just before the debug
 * renderer, once the opaque world and block entities are drawn; and once the whole level is drawn, through
 * {@code mixin.GameRendererMixin}.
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
        context.register(LightShaders.TRANSLUCENT, LightShaders.FORMAT, LightShaders::translucentLoaded);
        context.register(LightShaders.PARTIAL_LIGHTS, LightShaders.FORMAT, LightShaders::partialLightsLoaded);
        context.register(LightShaders.PARTIAL_STAND_IN, LightShaders.FORMAT, LightShaders::partialStandInLoaded);
        context.register(LightShaders.PARTIAL_TRANSLUCENT, LightShaders.FORMAT,
            LightShaders::partialTranslucentLoaded);
        context.register(LightShaders.WRAPPING_LIGHTS, LightShaders.FORMAT, LightShaders::wrappingLightsLoaded);
        context.register(LightShaders.WRAPPING_STAND_IN, LightShaders.FORMAT, LightShaders::wrappingStandInLoaded);
        context.register(LightShaders.WRAPPING_TRANSLUCENT, LightShaders.FORMAT,
            LightShaders::wrappingTranslucentLoaded);
        context.register(LightShaders.PARTICLES, DefaultVertexFormat.PARTICLE, LightShaders::particlesLoaded);
        context.register(LightShaders.HAND, LightShaders.FORMAT, LightShaders::handLoaded);
        for (ResourceLocation name : LightShaders.HALF) {
            context.register(name, LightShaders.FORMAT, shader -> LightShaders.halfLoaded(name, shader));
        }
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

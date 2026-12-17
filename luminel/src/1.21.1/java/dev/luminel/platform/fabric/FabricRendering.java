package dev.luminel.platform.fabric;

import dev.luminel.LevelFrame;
import dev.luminel.Luminel;
import dev.luminel.LuminelClient;
import dev.luminel.render.LightShaderLoader;
import dev.luminel.render.LightShaders;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.resource.IdentifiableResourceReloadListener;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.impl.client.rendering.FabricShaderProgram;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * The wiring into Fabric's render events on 1.21.1: loads Luminel's shaders ({@link LightShaderLoader}, the particles'
 * among the game's core shaders) and hands {@link LevelFrame} its moments: once the frustum is set up, before the
 * terrain; before the block outline, once the block entities are drawn; just before the debug renderer, once the
 * opaque world is drawn; and once the whole level is drawn, through {@code mixin.GameRendererMixin}.
 */
public final class FabricRendering {
    /** The phase flushing the block entities before other mods buffer their own outlines, which stay unlit. */
    private static final ResourceLocation BEFORE_OUTLINES = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID,
        "before_outlines");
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
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new ShaderReload());
        CoreShaderRegistrationCallback.EVENT.register(FabricRendering::registerShaders);
        WorldRenderEvents.START.register(rendering::keepView);
        WorldRenderEvents.AFTER_SETUP.register(rendering::keepFrustum);
        WorldRenderEvents.BEFORE_BLOCK_OUTLINE.addPhaseOrdering(BEFORE_OUTLINES, Event.DEFAULT_PHASE);
        WorldRenderEvents.BEFORE_BLOCK_OUTLINE.register(BEFORE_OUTLINES, rendering::beforeOutline);
        WorldRenderEvents.BEFORE_DEBUG_RENDER.register(context -> rendering.atOpaque());
        wired = rendering;
    }

    private static void registerShaders(CoreShaderRegistrationCallback.RegistrationContext context)
        throws IOException {
        for (LightShaders.Program program : LightShaders.programs()) {
            if (program.core()) {
                context.register(program.name(), program.format(), program.loaded());
            }
        }
    }

    /** Hands over the moment the whole level is drawn; called by the mixin. */
    public static void afterLevel() {
        if (wired != null) {
            LevelFrame.afterLevel(wired.client, wired.modelView, wired.cameraPos, wired.cullFrustum);
        }
    }

    private void keepView(WorldRenderContext context) {
        //? if >=1.21.1 {
        modelView.set(context.positionMatrix());
        //?} else {
        /*modelView.set(context.matrixStack().last().pose());
        *///?}
        cameraPos = context.camera().getPosition();
    }

    /** Keeps the frustum the level is culled by once it is set up, and hands over that moment, before the terrain. */
    private void keepFrustum(WorldRenderContext context) {
        cullFrustum = context.frustum();
        LevelFrame.beforeLevel(client, modelView, cameraPos, cullFrustum);
    }

    /** Hands over the moment the block entities are drawn, which this event follows every frame; keeps the outline. */
    private boolean beforeOutline(WorldRenderContext context, HitResult hit) {
        LevelFrame.afterBlockEntities(client);
        return true;
    }

    private void atOpaque() {
        LevelFrame.atOpaque(client, modelView, cameraPos, cullFrustum);
    }

    /** Luminel's shaders' loading, under the name Fabric orders reload listeners by. */
    private static final class ShaderReload implements IdentifiableResourceReloadListener {
        private final LightShaderLoader loader = new LightShaderLoader(FabricShaderProgram::new);

        @Override
        public ResourceLocation getFabricId() {
            return ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID, "shaders");
        }

        @Override
        public CompletableFuture<Void> reload(PreparationBarrier barrier, ResourceManager resources,
            ProfilerFiller preparing, ProfilerFiller applying, Executor background, Executor renderThread) {
            return loader.reload(barrier, resources, preparing, applying, background, renderThread);
        }
    }
}

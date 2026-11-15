package dev.luminel.platform.neoforge;

import dev.luminel.LuminelClient;
import dev.luminel.backend.Frame;
import dev.luminel.render.LightShaders;
import dev.luminel.render.Shaping;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The library's wiring into NeoForge's render events on 1.21.1: the light shaders are registered as the game loads its
 * shaders, and the lights are drawn once the opaque world, entities and block entities included, is on the main
 * target, from the stage event fired there, with the event's view (the renderer takes the projection from the game)
 * and the frustum the game culled the level by, so the lights in sight are ranked first. Under an Iris shader pack they
 * are drawn once the whole level is, over the pack's finished picture instead, since the pack's own passes paint over
 * anything put on the main target sooner.
 */
public final class NeoForgeRendering {
    private final LuminelClient client;

    private NeoForgeRendering(LuminelClient client) {
        this.client = client;
    }

    /** Wires the client's drawing to the game's render events, where this version draws. */
    public static void wire(IEventBus modBus, LuminelClient client) {
        NeoForgeRendering rendering = new NeoForgeRendering(client);
        modBus.addListener(NeoForgeRendering::registerShaders);
        NeoForge.EVENT_BUS.addListener(rendering::drawAtStage);
    }

    private static void registerShaders(RegisterShadersEvent event) {
        for (Map.Entry<Shaping, ResourceLocation> shader : LightShaders.locations().entrySet()) {
            Shaping shaping = shader.getKey();
            event.registerShader(load(event, shader.getValue()), loaded -> LightShaders.loaded(shaping, loaded));
        }
    }

    private static ShaderInstance load(RegisterShadersEvent event, ResourceLocation location) {
        try {
            return new ShaderInstance(event.getResourceProvider(), location, LightShaders.FORMAT);
        } catch (IOException e) {
            throw new UncheckedIOException("Luminel's light shader " + location + " could not be loaded", e);
        }
    }

    /**
     * Draws at the two stages lights may go: after block entities without a shader pack, after the level with one.
     * Whether a pack is in use is asked at each, so that neither stage misses the change.
     */
    private void drawAtStage(RenderLevelStageEvent event) {
        RenderLevelStageEvent.Stage stage = event.getStage();
        if (stage == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES && !client.noteShaderPack()) {
            drawLights(event);
        } else if (stage == RenderLevelStageEvent.Stage.AFTER_LEVEL && client.noteShaderPack()) {
            drawLights(event);
        }
    }

    private void drawLights(RenderLevelStageEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        client.drawFrame(new Frame(event.getModelViewMatrix(), event.getCamera().getPosition(),
            minecraft.getMainRenderTarget(), event.getFrustum()),
            event.getPartialTick().getGameTimeDeltaPartialTick(false));
    }
}

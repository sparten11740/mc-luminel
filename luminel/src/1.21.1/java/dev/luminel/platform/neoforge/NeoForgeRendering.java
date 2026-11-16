package dev.luminel.platform.neoforge;

import dev.luminel.LevelFrame;
import dev.luminel.LuminelClient;
import dev.luminel.client.DebugReport;
import dev.luminel.render.LightShaders;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The library's wiring into NeoForge's render events on 1.21.1: the light shaders are registered as the game loads its
 * shaders, and {@link LevelFrame} is handed the moments the lights may be drawn at, from the stage events fired there,
 * with the event's view (the renderer takes the projection from the game) and the frustum the game culled the level
 * by: once the sky is drawn, before the terrain; once the opaque world, entities and block entities included, is on
 * the main target; and once the whole level is.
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
        NeoForge.EVENT_BUS.addListener(rendering::handOver);
        NeoForge.EVENT_BUS.addListener(rendering::addDebugLine);
    }

    /**
     * Adds Luminel's line to the debug screen's game information, before the help on its charts: the backend, the
     * lights drawn of those placed, the pass's time.
     */
    private void addDebugLine(CustomizeGuiOverlayEvent.DebugText event) {
        List<String> left = event.getLeft();
        int help = left.lastIndexOf("");
        left.add(help < 0 ? left.size() : help, DebugReport.debugScreenLine(client));
    }

    private static void registerShaders(RegisterShadersEvent event) {
        event.registerShader(load(event, LightShaders.LIGHTS), LightShaders::lightsLoaded);
        event.registerShader(load(event, LightShaders.STAND_IN), LightShaders::standInLoaded);
    }

    private static ShaderInstance load(RegisterShadersEvent event, ResourceLocation location) {
        try {
            return new ShaderInstance(event.getResourceProvider(), location, LightShaders.FORMAT);
        } catch (IOException e) {
            throw new UncheckedIOException("Luminel's light shader " + location + " could not be loaded", e);
        }
    }

    /** Hands over the stages the lights may be drawn at: after the sky, after block entities, after the level. */
    private void handOver(RenderLevelStageEvent event) {
        RenderLevelStageEvent.Stage stage = event.getStage();
        Vec3 camera = event.getCamera().getPosition();
        if (stage == RenderLevelStageEvent.Stage.AFTER_SKY) {
            LevelFrame.beforeLevel(client, event.getModelViewMatrix(), camera, event.getFrustum());
        } else if (stage == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            LevelFrame.atOpaque(client, event.getModelViewMatrix(), camera, event.getFrustum());
        } else if (stage == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            LevelFrame.afterLevel(client, event.getModelViewMatrix(), camera, event.getFrustum());
        }
    }
}

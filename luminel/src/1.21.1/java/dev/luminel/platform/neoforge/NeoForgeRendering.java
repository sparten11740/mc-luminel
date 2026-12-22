package dev.luminel.platform.neoforge;

import dev.luminel.LevelFrame;
import dev.luminel.LuminelClient;
import dev.luminel.client.DebugReport;
import dev.luminel.render.LightShaderLoader;
import dev.luminel.render.LightShaders;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The wiring into NeoForge's render events on 1.21.1: loads Luminel's shaders ({@link LightShaderLoader}, the
 * particles' among the game's core shaders) and hands {@link LevelFrame} the stages the lights may be drawn at.
 */
public final class NeoForgeRendering {
    private final LuminelClient client;

    private NeoForgeRendering(LuminelClient client) {
        this.client = client;
    }

    /** Wires the client's drawing to the game's render events, where this version draws. */
    public static void wire(IEventBus modBus, LuminelClient client) {
        NeoForgeRendering rendering = new NeoForgeRendering(client);
        modBus.addListener((RegisterClientReloadListenersEvent event) ->
            event.registerReloadListener(new LightShaderLoader(ShaderInstance::new)));
        modBus.addListener(NeoForgeRendering::registerShaders);
        NeoForge.EVENT_BUS.addListener(rendering::handOver);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, rendering::afterTranslucents);
        NeoForge.EVENT_BUS.addListener(rendering::addDebugLine);
    }

    private static void registerShaders(RegisterShadersEvent event) {
        for (LightShaders.Program program : LightShaders.programs()) {
            if (program.core()) {
                event.registerShader(load(event, program), program.loaded());
            }
        }
    }

    private static ShaderInstance load(RegisterShadersEvent event, LightShaders.Program program) {
        try {
            return new ShaderInstance(event.getResourceProvider(), program.name(), program.format());
        } catch (IOException e) {
            throw new UncheckedIOException("Luminel's shader " + program.name() + " could not be loaded", e);
        }
    }

    /** Adds Luminel's line to the debug screen's game information, before the help on its charts. */
    private void addDebugLine(CustomizeGuiOverlayEvent.DebugText event) {
        String line = DebugReport.debugScreenLine(client);
        if (line == null) {
            return;
        }
        List<String> left = event.getLeft();
        int help = left.lastIndexOf("");
        left.add(help < 0 ? left.size() : help, line);
    }

    /** Hands over the stages: after the sky, before the terrain; after block entities; after the level. */
    private void handOver(RenderLevelStageEvent event) {
        RenderLevelStageEvent.Stage stage = event.getStage();
        Vec3 camera = event.getCamera().getPosition();
        if (stage == RenderLevelStageEvent.Stage.AFTER_SKY) {
            LevelFrame.beforeLevel(client, event.getModelViewMatrix(), camera, event.getFrustum());
        } else if (stage == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            LevelFrame.afterBlockEntities(client);
            LevelFrame.atOpaque(client, event.getModelViewMatrix(), camera, event.getFrustum());
        } else if (stage == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            LevelFrame.afterLevel(client, event.getModelViewMatrix(), camera, event.getFrustum());
        }
    }

    /**
     * Hands over the end of the translucent terrain first of all listeners at that stage, so the second pass follows
     * that layer's draw and nothing a listener of another mod's draws there; such a mod's translucent geometry, which
     * the pass once lit when its listener happened to come first, it no longer lights.
     */
    private void afterTranslucents(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            client.afterTranslucents();
        }
    }
}

package dev.luminel.platform.neoforge;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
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
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The wiring into NeoForge's render events on 1.21.1: registers Luminel's shaders as the game loads its shaders and
 * hands {@link LevelFrame} the stages the lights may be drawn at.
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
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, rendering::afterTranslucents);
        NeoForge.EVENT_BUS.addListener(rendering::addDebugLine);
    }

    /** Adds Luminel's line to the debug screen's game information, before the help on its charts. */
    private void addDebugLine(CustomizeGuiOverlayEvent.DebugText event) {
        List<String> left = event.getLeft();
        int help = left.lastIndexOf("");
        left.add(help < 0 ? left.size() : help, DebugReport.debugScreenLine(client));
    }

    private static void registerShaders(RegisterShadersEvent event) {
        event.registerShader(load(event, LightShaders.LIGHTS, LightShaders.FORMAT), LightShaders::lightsLoaded);
        event.registerShader(load(event, LightShaders.STAND_IN, LightShaders.FORMAT), LightShaders::standInLoaded);
        event.registerShader(load(event, LightShaders.TRANSLUCENT, LightShaders.FORMAT),
            LightShaders::translucentLoaded);
        event.registerShader(load(event, LightShaders.PARTIAL_LIGHTS, LightShaders.FORMAT),
            LightShaders::partialLightsLoaded);
        event.registerShader(load(event, LightShaders.PARTIAL_STAND_IN, LightShaders.FORMAT),
            LightShaders::partialStandInLoaded);
        event.registerShader(load(event, LightShaders.PARTIAL_TRANSLUCENT, LightShaders.FORMAT),
            LightShaders::partialTranslucentLoaded);
        event.registerShader(load(event, LightShaders.WRAPPING_LIGHTS, LightShaders.FORMAT),
            LightShaders::wrappingLightsLoaded);
        event.registerShader(load(event, LightShaders.WRAPPING_STAND_IN, LightShaders.FORMAT),
            LightShaders::wrappingStandInLoaded);
        event.registerShader(load(event, LightShaders.WRAPPING_TRANSLUCENT, LightShaders.FORMAT),
            LightShaders::wrappingTranslucentLoaded);
        event.registerShader(load(event, LightShaders.PARTICLES, DefaultVertexFormat.PARTICLE),
            LightShaders::particlesLoaded);
        event.registerShader(load(event, LightShaders.HAND, LightShaders.FORMAT), LightShaders::handLoaded);
        for (ResourceLocation name : LightShaders.HALF) {
            event.registerShader(load(event, name, LightShaders.FORMAT),
                shader -> LightShaders.halfLoaded(name, shader));
        }
    }

    private static ShaderInstance load(RegisterShadersEvent event, ResourceLocation location, VertexFormat format) {
        try {
            return new ShaderInstance(event.getResourceProvider(), location, format);
        } catch (IOException e) {
            throw new UncheckedIOException("Luminel's shader " + location + " could not be loaded", e);
        }
    }

    /** Hands over the stages: after the sky, before the terrain; after block entities; after the level. */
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

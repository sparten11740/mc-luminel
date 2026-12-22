package dev.luminel.platform.forge;

import dev.luminel.LevelFrame;
import dev.luminel.LuminelClient;
import dev.luminel.client.DebugReport;
import dev.luminel.render.LightShaders;
import java.io.IOException;
import java.io.UncheckedIOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.client.event.CustomizeGuiOverlayEvent;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import org.joml.Matrix4f;

/** Maps Forge 47's pose stack and stages to the OpenGL renderer. */
final class ForgeRendering {
    private final LuminelClient client;
    /** The level's view, kept from AFTER_SKY: at AFTER_LEVEL Forge passes the projection's pose stack instead. */
    private final Matrix4f levelView = new Matrix4f();

    private ForgeRendering(LuminelClient client) {
        this.client = client;
    }

    static void wire(IEventBus modBus, LuminelClient client) {
        ForgeRendering rendering = new ForgeRendering(client);
        modBus.addListener(ForgeRendering::shaders);
        MinecraftForge.EVENT_BUS.addListener(rendering::stage);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, rendering::afterTranslucents);
        MinecraftForge.EVENT_BUS.addListener(rendering::debug);
    }

    private static void shaders(RegisterShadersEvent event) {
        for (LightShaders.Program program : LightShaders.programs()) {
            if (program.core()) {
                try {
                    event.registerShader(new ShaderInstance(event.getResourceProvider(), program.name(),
                        program.format()), program.loaded());
                } catch (IOException e) {
                    throw new UncheckedIOException("Could not load " + program.name(), e);
                }
            }
        }
    }

    /** Adds Luminel's line to the debug screen. Forge posts the event each frame, the screen shown or not. */
    private void debug(CustomizeGuiOverlayEvent.DebugText event) {
        if (!Minecraft.getInstance().options.renderDebug) {
            return;
        }
        String line = DebugReport.debugScreenLine(client);
        if (line == null) {
            return;
        }
        var lines = event.getLeft();
        int help = lines.lastIndexOf("");
        lines.add(help < 0 ? lines.size() : help, line);
    }

    /** Finish before other listeners add geometry inside Forge's translucent layer. */
    private void afterTranslucents(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            client.afterTranslucents();
        }
    }

    private void stage(RenderLevelStageEvent event) {
        var stage = event.getStage();
        var view = event.getPoseStack().last().pose();
        var camera = event.getCamera().getPosition();
        if (stage == RenderLevelStageEvent.Stage.AFTER_SKY) {
            levelView.set(view);
            LevelFrame.beforeLevel(client, view, camera, event.getFrustum());
        } else if (stage == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            LevelFrame.afterBlockEntities(client);
            LevelFrame.atOpaque(client, view, camera, event.getFrustum());
        } else if (stage == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            LevelFrame.afterLevel(client, levelView, camera, event.getFrustum());
        }
    }
}

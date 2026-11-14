package dev.luminel.platform.fabric;

import dev.luminel.LuminelClient;
import org.joml.Matrix4fc;
//? if <26.1 {
import dev.luminel.Luminel;
import dev.luminel.backend.Frame;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
//?}

/**
 * The library's wiring into Fabric's render events, as NeoForgeRendering's is into NeoForge's: the view and the
 * camera are kept as the level's render state is extracted, the projection as the game renderer hands it to the level
 * renderer (through {@code mixin.GameRendererMixin}, since Fabric's events carry only the wider projection used for
 * culling), and the lights are drawn once the opaque terrain is on the main target, before entities. Under an Iris
 * shader pack they are drawn once the whole level is, over the pack's finished picture instead, again through the
 * mixin, as Fabric has no event there. On 26.x the renderer is not ported yet, so nothing is wired and the lights are
 * not drawn.
 */
public final class FabricRendering {
    //? if <26.1 {
    /** The wiring the mixin reaches, once the client has started. */
    private static FabricRendering wired;

    private final LuminelClient client;
    /** The level's view matrix this frame, taking positions relative to the camera into view space. */
    private final Matrix4f modelView = new Matrix4f();
    /** The level's projection this frame, with the view bobbing and screen effects the depth was drawn with. */
    private final Matrix4f projection = new Matrix4f();
    private Vec3 cameraPos = Vec3.ZERO;
    /** Whether the mixin has handed over a projection at all; without one the lights would land in the wrong place. */
    private boolean projectionKept;
    /** Whether the missing projection has been logged, which is done once. */
    private boolean warned;

    private FabricRendering(LuminelClient client) {
        this.client = client;
    }
    //?}

    /** Wires the client's drawing to the game's render events, where this version draws. */
    public static void wire(LuminelClient client) {
        //? if <26.1 {
        FabricRendering rendering = new FabricRendering(client);
        WorldRenderEvents.END_EXTRACTION.register(rendering::keepView);
        WorldRenderEvents.BEFORE_ENTITIES.register(rendering::drawAfterOpaqueBlocks);
        wired = rendering;
        //?}
    }

    /** Keeps the level's projection as the game renderer hands it to the level renderer; called by the mixin. */
    public static void keepProjection(Matrix4fc projection) {
        //? if <26.1 {
        if (wired != null) {
            wired.projection.set(projection);
            wired.projectionKept = true;
        }
        //?}
    }

    /** Draws over the finished level when a shader pack is in use; called by the mixin once the level is drawn. */
    public static void afterLevel() {
        //? if <26.1 {
        if (wired != null && wired.client.shaderPackInUse()) {
            wired.drawLights();
        }
        //?}
    }
    //? if <26.1 {

    private void keepView(WorldExtractionContext context) {
        modelView.set(context.viewMatrix());
        cameraPos = context.camera().position();
        client.noteShaderPack();
    }

    private void drawAfterOpaqueBlocks(WorldRenderContext context) {
        if (!client.shaderPackInUse()) {
            drawLights();
        }
    }

    private void drawLights() {
        if (!projectionKept) {
            warnOnce();
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        client.drawFrame(new Frame(modelView, projection, cameraPos, minecraft.getMainRenderTarget()),
            minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false));
    }

    private void warnOnce() {
        if (!warned) {
            warned = true;
            Luminel.LOGGER.warn("The game renderer's mixin never handed over the projection; the lights are not drawn");
        }
    }
    //?}
}

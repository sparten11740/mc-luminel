package dev.luminel.playtest;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LitFrame;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4fStack;
//? if <1.21.11 {
/*import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
*///?}
//? if >=1.21.11 {
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
//?}
//? if >=1.21.11 && <26.2 {
import net.minecraft.client.renderer.MultiBufferSource;
//?}
//? if >=26.2 {
/*import net.minecraft.client.renderer.StagedVertexBuffer;
*///?}
//? if >=26.3 {
/*import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.commands.RenderPass;
import java.util.Optional;
import java.util.OptionalDouble;
*///?}

/**
 * A mod's own glow, as the play tests draw one: a red translucent square lying flat on the pad, drawn as strongly as
 * the script's light it stands for is not shown, the way a mod cross-fades its fallback halo with Luminel's light. It
 * is drawn over the light, from {@code LuminelApi.afterLights}, as a mod should, or under it, just before the backend
 * draws, the mistake the moment is there to prevent. Each version's way of drawing a quad at once is here, as a mod
 * drawing from that moment needs one.
 */
final class Glow {
    /** Half the square's side, in blocks. */
    private static final float HALF = 1F;
    /** The glow's colour, rrggbb, and how much of it shows while its light is not shown at all, from 0 to 1. */
    private static final int RGB = 0xFF2010;
    private static final float STRENGTH = 0.35F;
    //? if >=26.2 {
    /*/^* The room the square's vertices start with, in bytes. ^/
    private static final int STAGED_BYTES = 1024;

    private StagedVertexBuffer staged;
    *///?}

    private final ScriptLights lights;
    private boolean on;
    private boolean overLight;
    private double x;
    private double y;
    private double z;
    /** The name of the script's light the glow gives way to, or null for a glow at full strength. */
    private String light;
    /** The last frame announced, whose view a glow drawn under the next frame's light is drawn through. */
    private LitFrame last;

    Glow(ScriptLights lights) {
        this.lights = lights;
    }

    /** Draws the glow from the next frame, centred there, over the light or under it, giving way to that light. */
    void show(double x, double y, double z, boolean overLight, String light) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.overLight = overLight;
        this.light = light;
        on = true;
    }

    void hide() {
        on = false;
    }

    /** Whether the glow is drawn under the light, which takes being told of each frame before the backend draws. */
    boolean underLight() {
        return on && !overLight;
    }

    /** The moment after the lights: draws the glow there if it is to lie over them. */
    void afterLights(LitFrame frame) {
        last = frame;
        if (on && overLight) {
            draw(frame);
        }
    }

    /** The moment before the backend draws: draws the glow there if it is to lie under the lights. */
    void beforeLights() {
        if (!underLight() || last == null) {
            return;
        }
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.set(last.view());
        try {
            draw(last);
        } finally {
            modelView.popMatrix();
        }
    }

    /** The glow's colour, argb, as strong as its light is not shown this frame. */
    private int argb() {
        LightHandle handle = light == null ? null : lights.handle(light);
        float shown = handle == null ? 0F : handle.shown();
        return Math.round(255 * STRENGTH * (1F - shown)) << 24 | RGB;
    }

    private void draw(LitFrame frame) {
        float cx = (float) (x - frame.cameraX());
        float cy = (float) (y - frame.cameraY());
        float cz = (float) (z - frame.cameraZ());
        //? if <1.21.11 {
        /*RenderType layer = RenderType.debugQuads();
        *///?} else
        RenderType layer = RenderTypes.debugQuads();
        //? if <26.2 {
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        square(buffers.getBuffer(layer), cx, cy, cz, argb());
        buffers.endBatch(layer);
        //?} else {
        /*if (staged == null) {
            staged = new StagedVertexBuffer(() -> "Luminel test glow", STAGED_BYTES);
        }
        try {
            StagedVertexBuffer.Draw quads = staged.appendDraw(layer.format(), layer.primitiveTopology(), null);
            square(staged.getVertexBuilder(quads), cx, cy, cz, argb());
            staged.upload();
            StagedVertexBuffer.ExecuteInfo drawn = staged.getExecuteInfo(quads);
            if (drawn != null) {
                drawInPass(layer, drawn);
            }
        } finally {
            staged.endFrame();
        }
        *///?}
    }
    //? if >=26.2 && <26.3 {

    /*/^* Draws staged quads by their layer, which opens a pass onto its own target. ^/
    private static void drawInPass(RenderType layer, StagedVertexBuffer.ExecuteInfo drawn) {
        layer.prepare().drawFromBuffer(drawn);
    }
    *///?}
    //? if >=26.3 {

    /*/^* Draws staged quads by their layer's pipeline onto the level's picture, against its depth, in a pass. ^/
    private static void drawInPass(RenderType layer, StagedVertexBuffer.ExecuteInfo drawn) {
        RenderTarget level = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
            () -> "Luminel test glow", level.getColorTextureView(), Optional.empty(), level.getDepthTextureView(),
            OptionalDouble.empty())) {
            layer.prepare().drawFromBuffer(drawn, pass);
        }
    }
    *///?}

    /** A flat square round a place given from the camera, facing up. */
    private static void square(VertexConsumer consumer, float cx, float cy, float cz, int argb) {
        consumer.addVertex(cx - HALF, cy, cz - HALF).setColor(argb);
        consumer.addVertex(cx - HALF, cy, cz + HALF).setColor(argb);
        consumer.addVertex(cx + HALF, cy, cz + HALF).setColor(argb);
        consumer.addVertex(cx + HALF, cy, cz - HALF).setColor(argb);
    }
}

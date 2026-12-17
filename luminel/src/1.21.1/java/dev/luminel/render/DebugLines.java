package dev.luminel.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.luminel.lights.LightRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;

/**
 * Draws the debug overlay's lines with the game's own line render type, as its block outline is drawn: relative to
 * the camera, at a stage of the level where the game's model view holds the view's rotation.
 */
public final class DebugLines {
    private DebugLines() {
    }

    /** Draws the overlay's lines for this frame while it is on, seen from the camera at {@code camera}. */
    public static void draw(DebugOverlay overlay, LightRegistry registry, Vec3 camera) {
        if (!overlay.on()) {
            return;
        }
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        VertexConsumer consumer = buffers.getBuffer(RenderType.lines());
        PoseStack.Pose pose = new PoseStack().last();
        overlay.draw(registry,
            (x1, y1, z1, x2, y2, z2, argb) -> line(consumer, pose, camera, x1, y1, z1, x2, y2, z2, argb));
        buffers.endBatch(RenderType.lines());
    }

    /** One line, its ends taken relative to the camera, with the normal the line shader widens it across. */
    private static void line(VertexConsumer consumer, PoseStack.Pose pose, Vec3 camera, double x1, double y1, double z1,
        double x2, double y2, double z2, int argb) {
        float dx = (float) (x2 - x1);
        float dy = (float) (y2 - y1);
        float dz = (float) (z2 - z1);
        float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length == 0F) {
            return;
        }
        //? if >=1.21.1 {
        consumer.addVertex(pose, (float) (x1 - camera.x), (float) (y1 - camera.y), (float) (z1 - camera.z))
            .setColor(argb).setNormal(pose, dx / length, dy / length, dz / length);
        consumer.addVertex(pose, (float) (x2 - camera.x), (float) (y2 - camera.y), (float) (z2 - camera.z))
            .setColor(argb).setNormal(pose, dx / length, dy / length, dz / length);
        //?} else {
        /*consumer.vertex(pose.pose(), (float) (x1 - camera.x), (float) (y1 - camera.y), (float) (z1 - camera.z))
            .color(argb).normal(pose.normal(), dx / length, dy / length, dz / length).endVertex();
        consumer.vertex(pose.pose(), (float) (x2 - camera.x), (float) (y2 - camera.y), (float) (z2 - camera.z))
            .color(argb).normal(pose.normal(), dx / length, dy / length, dz / length).endVertex();
        *///?}
    }
}

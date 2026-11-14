package dev.lightspike.backend;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;

/**
 * What a backend needs of the frame being drawn, handed to it once the opaque world is on the main render target.
 *
 * @param modelView  the view matrix, taking world positions relative to the camera into view space
 * @param projection the projection matrix of the level, taking view space to clip space
 * @param cameraPos  where the camera is, in world coordinates
 * @param target     the main render target, holding the opaque world's colour and depth
 */
public record Frame(Matrix4fc modelView, Matrix4fc projection, Vec3 cameraPos, RenderTarget target) {
}

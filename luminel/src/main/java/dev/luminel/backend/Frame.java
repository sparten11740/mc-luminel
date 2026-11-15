package dev.luminel.backend;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;

/**
 * What a backend needs of the frame being drawn, handed to it once the opaque world is on the main render target. The
 * level's projection is not here: a backend reads it from the game where it draws, as the game's own projection
 * buffer from 1.21.11 on, since that alone carries the view bobbing the depth was drawn with and the loaders' events do
 * not all hand it over.
 *
 * @param modelView   the view matrix, taking world positions relative to the camera into view space
 * @param cameraPos   where the camera is, in world coordinates
 * @param target      the main render target, holding the opaque world's colour and depth
 * @param cullFrustum the frustum the game culled the level by this frame, by which the lights in sight are ranked
 *                    first, or null where the wiring hands none over and every light counts as in sight
 */
public record Frame(Matrix4fc modelView, Vec3 cameraPos, RenderTarget target, Frustum cullFrustum) {
    /** A frame whose wiring hands over no culling frustum, so that every light counts as in sight. */
    public Frame(Matrix4fc modelView, Vec3 cameraPos, RenderTarget target) {
        this(modelView, cameraPos, target, null);
    }
}

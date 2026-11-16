package dev.luminel.backend;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;

/**
 * What a backend needs of the frame being drawn, handed to it once the opaque world is on the main render target, or
 * before the level is drawn to a backend drawing inside a shader pack. The projection is not here: a backend reads it
 * from the game where it draws, as that alone carries the view bobbing the depth was drawn with.
 *
 * @param modelView   the view matrix, from world positions relative to the camera into view space
 * @param target      the main render target, holding the opaque world's colour and depth
 * @param cullFrustum the frustum the game culled the level by, for ranking lights in sight first; null while the
 *                    wiring has none, every light then counting as in sight
 * @param shadows     whether solid blocks stop the lights that ask for it this frame
 * @param shaderPack  whether a shader pack draws the world, so the picture is not the game's light on a surface's own
 *                    colour
 */
public record Frame(Matrix4fc modelView, Vec3 cameraPos, RenderTarget target, Frustum cullFrustum, boolean shadows,
    boolean shaderPack) {
    /** The frame as a version's wiring hands it over, before the client says what it is drawn with. */
    public Frame(Matrix4fc modelView, Vec3 cameraPos, RenderTarget target, Frustum cullFrustum) {
        this(modelView, cameraPos, target, cullFrustum, false, false);
    }

    /** The same frame with or without shadows, under a shader pack or not. */
    public Frame drawnWith(boolean shadows, boolean shaderPack) {
        return new Frame(modelView, cameraPos, target, cullFrustum, shadows, shaderPack);
    }
}

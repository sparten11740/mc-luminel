package dev.luminel.backend;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;

/**
 * What a backend needs of the frame being drawn, handed to it once the opaque world is on the main render target, or
 * before the level is drawn to a backend drawing inside a shader pack. The level's projection is not here: a backend
 * reads it from the game where it draws (its projection buffer, or RenderSystem's matrix on 1.21.1), since that alone
 * carries the view bobbing the depth was drawn with and the loaders' events do not all hand it over.
 *
 * @param modelView   the view matrix, taking world positions relative to the camera into view space
 * @param cameraPos   where the camera is, in world coordinates
 * @param target      the main render target, holding the opaque world's colour and depth
 * @param cullFrustum the frustum the game culled the level by this frame, by which the lights in sight are ranked
 *                    first, or null while the wiring has kept none yet, when every light counts as in sight
 * @param shadows     whether solid blocks stop the lights that ask for it this frame: the player has shadows on, the
 *                    backend draws them and a light of the frame asks for them
 * @param shaderPack  whether a shader pack draws the world this frame, whose picture is not the game's light on a
 *                    surface's own colour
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

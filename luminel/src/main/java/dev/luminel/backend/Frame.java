package dev.luminel.backend;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.luminel.render.GameLightGrid;
import dev.luminel.render.OcclusionGrid;
import dev.luminel.render.ShipShadows;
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
 *                    first, or null while the wiring has kept none yet, when every light counts as in sight
 * @param shadows     whether solid blocks stop the lights that ask for it this frame: the player has shadows on, the
 *                    backend draws them and a light of the frame asks for them
 * @param occlusion   the blocks round the camera that stop light, from which a backend drawing shadows works out the
 *                    shadows of the lights that ask for them, or null when there are none to draw or the backend
 *                    keeps its own record of the blocks ({@link Backend#needsOcclusionGrid})
 * @param ships       the ships of Sable's that may shadow the frame's lights, with their grids of the blocks that stop
 *                    light, for a backend drawing ships' shadows ({@link Backend#drawsShipShadows}), or null when
 *                    there is no grid round the camera
 * @param gameLight   the game's own light round the camera, a byte a block, from which our renderer finds the colour
 *                    of the game's light at each lit pixel, or null while the client keeps none
 */
public record Frame(Matrix4fc modelView, Vec3 cameraPos, RenderTarget target, Frustum cullFrustum, boolean shadows,
    OcclusionGrid occlusion, ShipShadows ships, GameLightGrid gameLight) {
    /** The frame as a version's wiring hands it over, before the client says whether it has shadows. */
    public Frame(Matrix4fc modelView, Vec3 cameraPos, RenderTarget target, Frustum cullFrustum) {
        this(modelView, cameraPos, target, cullFrustum, false, null, null, null);
    }

    /** The same frame with or without shadows, and the blocks that stop light given, or none, and the ships'. */
    public Frame withShadows(boolean shadows, OcclusionGrid grid, ShipShadows ships) {
        return new Frame(modelView, cameraPos, target, cullFrustum, shadows, grid, ships, gameLight);
    }

    /** The same frame with the game's light round the camera given, or none. */
    public Frame withGameLight(GameLightGrid grid) {
        return new Frame(modelView, cameraPos, target, cullFrustum, shadows, occlusion, ships, grid);
    }
}

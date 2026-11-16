package dev.luminel.backend;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.luminel.lights.DrawnLight;
import dev.luminel.render.GameLightGrid;
import dev.luminel.render.OcclusionGrid;
import dev.luminel.render.ShipShadows;
import dev.luminel.render.StandIns;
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
 * @param occlusion   the blocks round the camera that stop light, from which a backend drawing shadows works out the
 *                    shadows of the lights that ask for them, or null when there are none to draw or the backend
 *                    keeps its own record of the blocks ({@link Backend#needsOcclusionGrid})
 * @param ships       the ships of Sable's that may shadow the frame's lights, with their grids of the blocks that stop
 *                    light, for a backend drawing ships' shadows ({@link Backend#drawsShipShadows}), or null when
 *                    there is no grid round the camera
 * @param gameLight   the game's own light round the camera, a byte a block, from which our renderer finds the colour
 *                    of the game's light at each lit pixel, or null while the client keeps none
 * @param standIns    the game's light without the blocks lights stand in for, with which of a light's blocks are stood
 *                    in for, for a backend drawing stand-ins ({@link Backend#drawsStandIns}), or null while no light
 *                    stands in or the client keeps no grid of the game's light
 */
public record Frame(Matrix4fc modelView, Vec3 cameraPos, RenderTarget target, Frustum cullFrustum, boolean shadows,
    OcclusionGrid occlusion, ShipShadows ships, GameLightGrid gameLight, StandIns standIns) {
    /** The frame as a version's wiring hands it over, before the client says whether it has shadows. */
    public Frame(Matrix4fc modelView, Vec3 cameraPos, RenderTarget target, Frustum cullFrustum) {
        this(modelView, cameraPos, target, cullFrustum, false, null, null, null, null);
    }

    /** The same frame with or without shadows, and the blocks that stop light given, or none, and the ships'. */
    public Frame withShadows(boolean shadows, OcclusionGrid grid, ShipShadows ships) {
        return new Frame(modelView, cameraPos, target, cullFrustum, shadows, grid, ships, gameLight, standIns);
    }

    /** The same frame with the game's light round the camera given, or none, and that without stand-in blocks. */
    public Frame withGameLight(GameLightGrid grid, StandIns without) {
        return new Frame(modelView, cameraPos, target, cullFrustum, shadows, occlusion, ships, grid, without);
    }

    /**
     * How far a light of the frame stands in for the game light of its blocks, from 0, not at all, to 1, wholly: how
     * far it has taken over that of the blocks it lies in that give off light since the game's light without them was
     * ready to draw with ({@link StandIns#takenOver}), times its fade, so that their warm light gives way as the light
     * fades in and comes back as it fades out.
     */
    public float standInShare(DrawnLight light) {
        long[] blocks = light.standInBlocks();
        if (blocks.length == 0 || standIns == null || standIns.grid() == null) {
            return 0F;
        }
        return standIns.takenOver(blocks) * light.fade();
    }
}

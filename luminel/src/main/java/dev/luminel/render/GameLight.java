package dev.luminel.render;

import dev.luminel.backend.DrawnLight;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;

/**
 * The game's own light where a light hangs, as our renderer's shader reads it beyond the grid of the game's light round
 * the camera ({@link GameLightGrid}): the block light and the sky light there, packed as the texel of the game's
 * lightmap that gives that light's colour, block light across and sky light up, as the game's own shaders read the
 * lightmap. Within the grid's reach the shader finds the game's light on each surface itself, from the grid; beyond it,
 * fading in from 40 blocks to 48, it takes the surfaces a light's quad lights to lie in the light that light hangs in,
 * and divides what a surface shows by that colour to find the surface's own colour ({@code luminelSurface} in
 * {@code lighting.glsl}). A facing light is read half a block out along its facing, so that a strip lying on a wall
 * reads the air before the wall rather than the inside of the wall. A light aboard one of Sable's ships is read at its
 * place in the ship's plot ({@link DrawnLight#inLevel}), as the game lights the ship's blocks with the plot's light.
 */
public final class GameLight {
    /**
     * The game's light levels, 0 to 15, which are also its lightmap's texels along each axis; the shader's
     * {@code LUMINEL_LIGHT_LEVELS}.
     */
    public static final int LEVELS = 16;
    /** The sky light under the open sky, taken where no level is loaded. */
    private static final int FULL_SKY = LEVELS - 1;
    /** How far out along its facing a facing light's game light is read, in blocks: the air before what it lies on. */
    private static final double FACING_LIFT = 0.5;

    private GameLight() {
    }

    /**
     * The lightmap texel of the game's light where that light hangs: its block light times {@link #LEVELS} plus its sky
     * light, read at the middle of its stretch where the level keeps the blocks round it.
     */
    public static int texelOf(DrawnLight drawn) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return FULL_SKY;
        }
        DrawnLight light = drawn.inLevel();
        BlockPos at = BlockPos.containing((light.x1() + light.x2()) / 2 + light.facingX() * FACING_LIFT,
            (light.y1() + light.y2()) / 2 + light.facingY() * FACING_LIFT,
            (light.z1() + light.z2()) / 2 + light.facingZ() * FACING_LIFT);
        return level.getBrightness(LightLayer.BLOCK, at) * LEVELS + level.getBrightness(LightLayer.SKY, at);
    }
}

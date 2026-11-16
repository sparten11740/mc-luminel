package dev.luminel.render;

import dev.luminel.lights.DrawnLight;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;

/**
 * The game's light where a light hangs, packed as the game's lightmap texel (block light across, sky light up). Beyond
 * the grid round the camera ({@link GameLightGrid}) the shader takes the surfaces a light lights to lie in this light,
 * to find their own colour ({@code luminelSurface} in {@code lighting.glsl}). A light aboard one of Sable's ships is
 * read at its place in the plot ({@link DrawnLight#inLevel}), whose light the game lights the ship with.
 */
public final class GameLight {
    /** Light levels, 0 to 15, and lightmap texels on each axis; the shader's {@code LUMINEL_LIGHT_LEVELS}. */
    public static final int LEVELS = 16;
    /** The sky light under the open sky, taken where no level is loaded. */
    private static final int FULL_SKY = LEVELS - 1;
    /** How far out along its facing a facing light's game light is read, in blocks: the air before what it lies on. */
    private static final double FACING_LIFT = 0.5;

    private GameLight() {
    }

    /**
     * The lightmap texel of the game's light where that light hangs: block light times {@link #LEVELS} plus sky light,
     * read at the middle of its stretch.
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

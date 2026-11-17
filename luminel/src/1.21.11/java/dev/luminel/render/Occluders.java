package dev.luminel.render;

import net.minecraft.world.level.block.BeaconBeamBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Which blocks stop Luminel's light, for the occlusion grid: a full opaque cube, as Veil's shadows count them, or a
 * block the game's own light cannot pass, as tinted glass; slabs, glass, leaves, doors and the like let it through.
 * Stained glass and its panes tint it.
 */
public final class Occluders {
    /** The levels a block dims the game's light by when it lets none through. */
    private static final int DIMS_WHOLLY = 15;

    private Occluders() {
    }

    /** Whether a block in that state stops light: a full cube, or one dimming the game's light wholly. */
    public static boolean stopsLight(BlockState state) {
        return fullCube(state) || LightRules.dims(state) >= DIMS_WHOLLY;
    }

    /** Whether a block in that state hides what is behind it and fills its whole cube, as Veil's grid counts it. */
    public static boolean fullCube(BlockState state) {
        return state.canOcclude() && state.isSolidRender();
    }

    /** Whether a block in that state tints the light passing it: one that colours a beacon's beam. */
    public static boolean tints(BlockState state) {
        return state.getBlock() instanceof BeaconBeamBlock;
    }
}

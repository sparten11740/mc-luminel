package dev.luminel.render;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.BeaconBeamBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Which blocks stop Luminel's light whole, for the occlusion grid: a full opaque cube, as Veil's shadows count them,
 * or a block the game's own light cannot pass, as tinted glass. Slabs, stairs, snow, doors and trapdoors stop it by
 * their shapes ({@link ShapedBlocks}); glass and leaves let it through, stained glass and its panes tinting it. On
 * 1.21.1 the game asks a block's place whether it is solid; every block answers from its state alone, so none is given.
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
        return state.canOcclude() && state.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    /** Whether a block in that state tints the light passing it: one that colours a beacon's beam. */
    public static boolean tints(BlockState state) {
        return state.getBlock() instanceof BeaconBeamBlock;
    }
}

package dev.luminel.render;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Which blocks stop Luminel's light on this version, for the occlusion grid: a full cube the game draws opaque, such
 * as stone, concrete or planks, as Veil's shadows count them. Slabs, stairs, glass, leaves, doors and the like let the
 * light through for now, as they let some of the view through. On 1.21.1 the game asks a block's place whether it is
 * solid; every block it is asked of answers from its state alone, so no place is given.
 */
public final class Occluders {
    private Occluders() {
    }

    /** Whether a block in that state stops light: it hides what is behind it and fills its whole cube. */
    public static boolean stopsLight(BlockState state) {
        return state.canOcclude() && state.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }
}

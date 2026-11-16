package dev.luminel.render;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Which blocks stop Luminel's light, for the occlusion grid: a full opaque cube, as Veil's shadows count them. On
 * 1.21.1 the game asks a block's place whether it is solid; every block answers from its state alone, so none is given.
 */
public final class Occluders {
    private Occluders() {
    }

    /** Whether a block in that state stops light: it hides what is behind it and fills its whole cube. */
    public static boolean stopsLight(BlockState state) {
        return state.canOcclude() && state.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }
}

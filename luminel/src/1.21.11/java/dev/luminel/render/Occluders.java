package dev.luminel.render;

import net.minecraft.world.level.block.state.BlockState;

/**
 * Which blocks stop Luminel's light, for the occlusion grid: a full opaque cube, as Veil's shadows count them; slabs,
 * glass, leaves, doors and the like let it through.
 */
public final class Occluders {
    private Occluders() {
    }

    /** Whether a block in that state stops light: it hides what is behind it and fills its whole cube. */
    public static boolean stopsLight(BlockState state) {
        return state.canOcclude() && state.isSolidRender();
    }
}

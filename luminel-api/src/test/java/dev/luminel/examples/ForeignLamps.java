package dev.luminel.examples;

import dev.luminel.api.LightOwner;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;

/** Keeps one light group per block entity without adding a field to the block entity. */
final class ForeignLamps {
    private static final LightOwner OWNER = LuminelApi.owner("mymod");

    /** Updates a lit block entity each client tick, even off screen. */
    static void tick(BlockEntity lamp, int rgb) {
        BlockPos pos = lamp.getBlockPos();
        OWNER.groupFor(lamp, lamp.getLevel()).lease(10)
            .set(PointLight.at(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5).color(rgb).reach(8));
    }

    /** Releases the group immediately and lets any visible light fade out. */
    static void removed(BlockEntity lamp) {
        OWNER.forget(lamp);
    }

    /** Returns the lamp's visibility, or 0 after removal. Draw its halo at 1 - visibility. */
    static float visibility(BlockEntity lamp) {
        return OWNER.existingGroup(lamp).map(group -> group.visibility(0)).orElse(0F);
    }
}

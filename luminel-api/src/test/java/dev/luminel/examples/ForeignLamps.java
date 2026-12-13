package dev.luminel.examples;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;

/** Lights on block entities this mod does not own, a group each, which Luminel keeps for them. */
final class ForeignLamps {
    private static final LightOwner OWNER = LuminelApi.owner("mymod");

    /** Each client tick of a lit block entity, on screen or not. */
    static void tick(BlockEntity lamp, int rgb) {
        BlockPos pos = lamp.getBlockPos();
        OWNER.groupFor(lamp, lamp.getLevel()).lease(10)
            .set(PointLight.at(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5).color(rgb).reach(8));
    }

    /** Releases the group immediately and lets any visible light fade out. */
    static void removed(BlockEntity lamp) {
        OWNER.forget(lamp);
    }

    /** How visible its light is this frame, for a halo drawn at 1 - visibility(); 0 once it is removed. */
    static float visibility(BlockEntity lamp) {
        LightGroup light = OWNER.existingGroup(lamp);
        return light == null ? 0 : light.visibility(0);
    }
}

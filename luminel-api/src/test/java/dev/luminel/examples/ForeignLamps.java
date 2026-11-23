package dev.luminel.examples;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import java.util.List;

/** Lights on block entities this mod does not own, a group each, which Luminel keeps for them. */
final class ForeignLamps {
    private static final LightOwner OWNER = LuminelApi.owner("mymod");

    /** Each client tick of a lit block entity, on screen or not. */
    static void tick(BlockEntity lamp, int rgb) {
        BlockPos pos = lamp.getBlockPos();
        OWNER.groupFor(lamp, lamp.getLevel()).lease(10)
            .set(List.of(PointLight.at(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5).colour(rgb).reach(8)));
    }

    /** As the block entity is removed: its light goes at once. */
    static void removed(BlockEntity lamp) {
        OWNER.forget(lamp);
    }

    /** How strongly its light is drawn this frame, for a halo drawn at 1 - shown(); 0 once it is removed. */
    static float shown(BlockEntity lamp) {
        LightGroup light = OWNER.keptGroup(lamp);
        return light == null ? 0 : light.shown(0);
    }
}

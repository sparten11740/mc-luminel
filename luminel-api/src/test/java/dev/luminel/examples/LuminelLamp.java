package dev.luminel.examples;

import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import java.util.List;

/** A lamp block's light through Luminel: made by its block entity on the client, set from its client tick. */
final class LuminelLamp {
    /** The lamp's own group, leased: its light goes a second after the lamp last ticks, should nothing clear it. */
    private final LightGroup light = LuminelApi.owner("mymod").group().lease(20);

    /** Each client tick of the lamp, seen or not: its light in the middle of its block, 0xRRGGBB, reach in blocks. */
    void tick(BlockPos pos) {
        light.set(List.of(PointLight.at(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5).colour(0xFFAA33)
            .reach(Light.reachOfLevel(14))));
    }

    /** As the lamp's block entity is removed: the light goes at once, not when the lease runs out. */
    void removed() {
        light.clear();
    }

    /** How strongly the lamp's light was drawn in the last frame, from 0 (not at all) to 1 (whole). */
    float shown() {
        return light.shown(0);
    }
}

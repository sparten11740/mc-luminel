package dev.luminel.examples;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;

/** One lamp's light, created on its first client tick. */
final class LuminelLamp {
    /** Expires after 20 ticks without an update. */
    private final LightGroup light = LuminelApi.owner("mymod").newGroup().lease(20);

    /** Centers the light in the block and replaces its level-14 glow. */
    void tick(BlockPos pos) {
        light.set(PointLight.at(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5).color(0xFFAA33)
            .standsInFor(14));
    }

    /** Starts the fade when the block entity goes away. */
    void removed() {
        light.clear();
    }

    /** Returns the lamp's visibility this frame, from 0 to 1. */
    float visibility() {
        return light.visibility(0);
    }
}

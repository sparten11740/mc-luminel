package dev.luminel.examples;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;

/** The block entity encapsulates Luminel related logic in a separate class. */
final class LuminelLamp {
    /** A leased light, removed after 20 ticks (1s) unless refreshed (see tick). */
    private final LightGroup light = LuminelApi.owner("mymod").newGroup().lease(20);

    /** Keep the light centered in the block, taking over the block's level-14 light. */
    void tick(BlockPos pos) {
        light.set(PointLight.at(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5).color(0xFFAA33)
            .standsInFor(14));
    }

    /** Fades the light out upon removal. */
    void removed() {
        light.clear();
    }

    /** How visible the light at index 0 was this frame, from 0 to 1. */
    float visibility() {
        return light.visibility(0);
    }
}

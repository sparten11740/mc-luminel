package dev.luminel.examples;

import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import java.util.List;

/** A neon lamp's light: its block gives off game light, and the lamp's own colour stands in for that light. */
final class NeonLamp {
    /** The light level the lamp's block gives off, as the block's properties say. */
    static final int LIGHT_LEVEL = 12;

    private final LightGroup light = LuminelApi.owner("mymod").group().lease(20);

    /** Each client tick of the lamp: its light in the middle of its block, reaching as far as the block's own. */
    void tick(BlockPos pos, int colour) {
        light.set(List.of(PointLight.at(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5).colour(colour)
            .reach(Light.reachOfLevel(LIGHT_LEVEL)).standingIn(true)));
    }

    /** As the lamp's block entity is removed. */
    void removed() {
        light.clear();
    }
}

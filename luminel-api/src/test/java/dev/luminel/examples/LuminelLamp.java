package dev.luminel.examples;

import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import java.util.List;

/** A lamp block's light, made by its block entity on the client. */
final class LuminelLamp {
    /** Leased: the light goes a second after the lamp last ticks, if nothing clears it first. */
    private final LightGroup light = LuminelApi.owner("mymod").group().lease(20);

    /** Each client tick, on screen or not: a light in the middle of the block, standing in for its game light. */
    void tick(BlockPos pos) {
        light.set(List.of(PointLight.at(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5).colour(0xFFAA33)
            .reach(Light.reachOfLevel(14)).standingIn(true)));
    }

    /** As the block entity is removed: the light fades out. */
    void removed() {
        light.clear();
    }

    /** How strongly the light was drawn this frame, from 0 to 1. */
    float shown() {
        return light.shown(0);
    }
}

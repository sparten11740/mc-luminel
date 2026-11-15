package dev.luminel.examples;

import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import java.util.List;

/** A lamp's real light, through Luminel: a group of its own, set from the lamp's client tick. */
final class LampLight {
    private final LightGroup light = LuminelApi.owner("mymod").group().lease(20);  // gone a second after the last set

    /** Each client tick of the lamp's block entity, on screen or not: says where the light is and keeps it alive. */
    void tick(double x, double y, double z) {
        light.set(List.of(PointLight.at(x, y, z).colour(0xFFAA33).reach(Light.reachOfLevel(14))));  // 0xRRGGBB, blocks
    }

    /** As the block entity is removed: the light goes at once, not when the lease runs out. */
    void removed() {
        light.clear();
    }

    /** Whether real light is drawn on this client; the lamp draws its own halo when it is not. */
    static boolean drawing() {
        return LuminelApi.drawing();
    }
}

package dev.luminel.examples;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;

/** A lamp's light through Luminel, set from the lamp's client tick. */
final class LampLight {
    private final LightGroup light = LuminelApi.owner("mymod").newGroup().lease(20);  // gone 1s after the last set

    /** Each client tick of the lamp's block entity, on screen or not. */
    void tick(double x, double y, double z) {
        light.set(PointLight.at(x, y, z).color(0xFFAA33).reach(14));  // 0xRRGGBB, blocks
    }

    /** As the block entity is removed: the light fades out. */
    void removed() {
        light.clear();
    }

    /** Whether light is drawn on this client; the lamp draws its own halo when it is not. */
    static boolean drawing() {
        return LuminelApi.drawing();
    }
}

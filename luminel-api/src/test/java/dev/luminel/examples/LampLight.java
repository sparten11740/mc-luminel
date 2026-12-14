package dev.luminel.examples;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;

/** One lamp per block entity. */
final class LampLight {
    private final LightGroup light = LuminelApi.owner("mymod").newGroup().lease(20);

    /** Update the lamp even when the player is looking away. */
    void tick(double x, double y, double z) {
        light.set(PointLight.at(x, y, z).color(0xFFAA33).reach(14));
    }

    /** Start fading out as soon as the block entity goes away. */
    void removed() {
        light.clear();
    }

    /** Use the mod's own glow when Luminel has no active renderer. */
    static boolean drawing() {
        return LuminelApi.drawing();
    }
}

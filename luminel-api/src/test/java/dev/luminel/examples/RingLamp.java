package dev.luminel.examples;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.SpotLight;
import dev.luminel.api.SpotMask;

/** A lamp shining a ring on the floor below it. */
final class RingLamp {
    /** Drawn once and shared by every lamp. */
    private static final SpotMask RING = SpotMask.draw(64, 64, RingLamp::pixel).angle(20);

    /** Call it from your client setup. It loads the class and with it the mask. */
    static void load() {
    }

    private final LightGroup light = LuminelApi.owner("mymod").newGroup().lease(20);

    /** Keeps the ring on the floor on each client tick. */
    void tick(double x, double y, double z) {
        light.set(SpotLight.at(x, y, z).cone(30, 45).reach(16).mask(RING));
    }

    /** White on the ring, transparent everywhere else. */
    private static int pixel(int x, int y) {
        double fromMiddle = Math.hypot(x - 31.5, y - 31.5);
        return fromMiddle > 20 && fromMiddle < 28 ? 0xFFFFFFFF : 0;
    }
}

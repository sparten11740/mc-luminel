package dev.luminel.examples;

import dev.luminel.api.LightGroup;
import dev.luminel.api.PointLight;
import dev.luminel.api.SegmentLight;
import dev.luminel.api.SpotLight;

/** The README's table of light kinds, a line each. */
final class LightKinds {
    private LightKinds() {
    }

    static void lamp(LightGroup group, double x, double y, double z) {
        group.set(PointLight.at(x, y, z).color(0xFFAA33).reach(14));
    }

    static void strip(LightGroup group, double x1, double y1, double z1, double x2, double y2, double z2) {
        group.set(SegmentLight.between(x1, y1, z1, x2, y2, z2).color(0x33DDFF));
    }

    static void beam(LightGroup group, double x, double y, double z) {
        group.set(SpotLight.at(x, y, z).aim(0, 0, -1).cone(12, 25));
    }
}

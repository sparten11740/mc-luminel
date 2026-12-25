package dev.luminel.examples;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.SpotLight;

/** A searchlight whose beam starts as wide as its lens. */
final class Searchlight {
    private final LightGroup light = LuminelApi.owner("mymod").newGroup().lease(20);

    /** Shines east from the middle of its lens on each client tick. */
    void tick(double x, double y, double z) {
        light.set(SpotLight.at(x, y, z).aim(1, -0.1, 0).cone(10, 14).reach(32).haze(0.3F).lens(0.3F));
    }
}

package dev.luminel.examples;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.SpotLight;

/** A ceiling lamp whose beam shows in the air. */
final class DustyLamp {
    private final LightGroup light = LuminelApi.owner("mymod").newGroup().lease(20);

    /** Shines down through slightly dusty air on each client tick. */
    void tick(double x, double y, double z) {
        light.set(SpotLight.at(x, y, z).cone(18, 28).reach(16).haze(0.3F));
    }

    /** Whether to draw your own beam, because Luminel shows none right now. */
    boolean drawsOwnBeam() {
        return !LuminelApi.status().haze();
    }
}

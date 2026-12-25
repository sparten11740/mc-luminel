package dev.luminel.examples;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LightState;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.SpotLight;
import java.util.List;

/** A mast lamp: a narrow beam for the middle of the field and an ordinary one for the ground below. */
final class MastLamp {
    private final LightGroup light = LuminelApi.owner("mymod").newGroup().lease(20);

    /** Shines east from the top of the mast on each client tick. */
    void tick(double x, double y, double z) {
        light.set(List.of(
            SpotLight.at(x, y, z).aim(1, -0.5, 0).cone(10, 22).farReach(96).countsAs(14),
            SpotLight.at(x, y, z).aim(1, -1.2, 0).cone(20, 45).reach(32).countsAs(150)));
    }

    /** Whether the narrow beam is dark, because its shadows aren't ready or there's no room for them. */
    boolean isDark() {
        return light.state(0) == LightState.WAITING_FOR_SHADOW;
    }
}

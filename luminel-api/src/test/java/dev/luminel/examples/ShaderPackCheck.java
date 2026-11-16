package dev.luminel.examples;

import dev.luminel.api.LightStatus;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.SpotLight;

/** Whether the flashlight's beam is Luminel's on this client, or the mod's own cone of light. */
final class ShaderPackCheck {
    private ShaderPackCheck() {
    }

    /** Whether spot lights are drawn: not where nothing draws, nor under a shader pack drawing the lights itself. */
    static boolean spotsDrawn() {
        LightStatus status = LuminelApi.status();
        return status.drawing() && status.draws(SpotLight.class);
    }
}

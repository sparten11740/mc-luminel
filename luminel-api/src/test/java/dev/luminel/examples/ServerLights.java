package dev.luminel.examples;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;

/** Flares the server asks for in packets, handed from the network thread to the client's main thread to be lit. */
final class ServerLights {
    /** How long a flare stays lit, in client ticks: five seconds. */
    private static final int FLARE_TICKS = 100;

    private final LightGroup flares = LuminelApi.owner("mymod").group();

    /** As the packet arrives, on the network thread: Luminel takes lights on the client's main thread alone. */
    void received(double x, double y, double z, int colour) {
        Minecraft.getInstance().execute(() -> flares.flash(PointLight.at(x, y, z).colour(colour).reach(16),
            FLARE_TICKS));
    }
}

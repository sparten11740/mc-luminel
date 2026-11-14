package dev.luminel.platform.fabric;

import dev.luminel.LuminelClient;

/**
 * The library's wiring into Fabric's render events, where this version draws: none yet, so the lights are not drawn
 * on Fabric and consumers keep their own fallbacks.
 */
public final class FabricRendering {
    private FabricRendering() {
    }

    /** Wires the client's drawing to the game's render events, where this version draws. */
    public static void wire(LuminelClient client) {
    }
}

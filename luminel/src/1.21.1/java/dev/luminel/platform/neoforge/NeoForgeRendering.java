package dev.luminel.platform.neoforge;

import dev.luminel.LuminelClient;
import net.neoforged.bus.api.IEventBus;

/**
 * The library's wiring into NeoForge's render events. 1.21.1 has no renderer of its own yet, so nothing is wired: the
 * lights are not drawn and consumers keep their own fallbacks. A 1.21.1 renderer hooks into the game here.
 */
public final class NeoForgeRendering {
    private NeoForgeRendering() {
    }

    /** Wires the client's drawing to the game's render events, where this version draws. */
    public static void wire(IEventBus modBus, LuminelClient client) {
    }
}

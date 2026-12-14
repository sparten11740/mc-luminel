package dev.luminel.examples;

import dev.luminel.api.LuminelApi;

/** Checks whether this client can use the integration. */
final class LuminelCheck {
    static volatile boolean active;

    private LuminelCheck() {
    }

    /** Call once at startup with the loader's result for the mod ID "luminel". */
    static void clientStarted(boolean installed) {
        active = installed && LuminelApi.atLeast(1, 0);
    }

    /** Skips copies of the world such as schematic previews. */
    static boolean lightsIn(Level level) {
        return active && level == Minecraft.getInstance().level;
    }
}

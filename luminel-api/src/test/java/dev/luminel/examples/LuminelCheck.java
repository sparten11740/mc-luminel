package dev.luminel.examples;

import dev.luminel.api.LuminelApi;

/** Whether this mod lights anything through Luminel. */
final class LuminelCheck {
    /** Luminel is installed and has the API this mod was built against, 0.2. */
    static volatile boolean active;

    private LuminelCheck() {
    }

    /** Called once as the client starts, with whether the loader has the mod "luminel". */
    static void clientStarted(boolean installed) {
        active = installed && LuminelApi.atLeast(0, 2);
    }

    /** Lights belong to the client's own level, never to a copy of the world drawn elsewhere. */
    static boolean lightsIn(Level level) {
        return active && level == Minecraft.getInstance().level;
    }
}

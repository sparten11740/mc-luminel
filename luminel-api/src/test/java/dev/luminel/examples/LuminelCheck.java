package dev.luminel.examples;

import dev.luminel.api.LuminelApi;

/** Whether this mod lights anything through Luminel. */
final class LuminelCheck {
    static volatile boolean active;

    private LuminelCheck() {
    }

    /** Called once as the client starts, with whether the loader has the mod "luminel". */
    static void clientStarted(boolean installed) {
        active = installed && LuminelApi.atLeast(1, 0);
    }

    /** Only for blocks in the world the player is in, not in copies of it drawn elsewhere, like a schematic preview. */
    static boolean lightsIn(Level level) {
        return active && level == Minecraft.getInstance().level;
    }
}

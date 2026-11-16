package dev.luminel.examples;

import dev.luminel.api.LuminelApi;

/** Whether the mod lights anything through Luminel: settled once as the client starts, asked before every call. */
final class LuminelCheck {
    /** Whether Luminel is installed and carries the API this mod was built against, 0.1; false until then. */
    static volatile boolean active;

    private LuminelCheck() {
    }

    /**
     * As the client starts, given whether the loader has the mod "luminel". Luminel's classes are touched only once
     * the loader has said yes, so the mod runs without it.
     */
    static void clientStarted(boolean installed) {
        active = installed && LuminelApi.atLeast(0, 1);
    }

    /**
     * Whether what is in that level places lights: only in the client's own level, never in a copy of the world drawn
     * elsewhere, as a moving contraption or a Ponder scene draws one, whose positions are not where it is drawn.
     */
    static boolean lightsIn(Level level) {
        return active && level == Minecraft.getInstance().level;
    }
}
